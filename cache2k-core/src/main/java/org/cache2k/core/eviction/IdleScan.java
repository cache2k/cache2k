// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.CacheClosedException;
import org.cache2k.core.internal.InternalCacheCloseContext;
import org.cache2k.core.internal.NeedsClose;
import org.cache2k.api.operation.Scheduler;
import org.cache2k.api.operation.TimeReference;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Scans for idle entries. This uses a scheduler to wakeup in regular intervals and adds
 * additional scans in the eviction and eventually evicts the entry if it had no access since
 * its last scan. Each scan stamps the entry with the time of the {@link IdleStampClock}.
 * The eviction scans an entry again only when its stamp is at least one idle scan time old,
 * so the scans of an entry are at least one idle scan time apart, the pacing of the scans
 * below is only an upper limit. The duration of
 * the scan round is controlled via
 * {@link org.cache2k.api.Cache2kBuilder#idleScanTime(long, TimeUnit)} If there is normal eviction
 * activity in the cache, e.g. when a capacity limit is configured, only the difference of
 * scans is executed to achieve the configured scan time to cover all cached entries.
 * If eviction scans are more than needed for a the scan round time, the processing stops
 * and waits for a full round duration.
 *
 * @author Jens Wilke
 */
public class IdleScan implements NeedsClose {

  private static final long IDLE = -1;

  private final long roundTicks;
  private final long stampTicks;
  private final Scheduler scheduler;
  private final TimeReference clock;
  private final Eviction eviction;
  private final IdleStampClock stampClock;
  /** Start of the idle period, the check for a new round is done once per round */
  private long idleStartTicks;
  /** Only for toString output */
  private long lastWakeupTicks;
  private long roundStartTicks = IDLE;
  /** Scan count at round start */
  private long roundStartScans;
  /** Size at round start. */
  private long scansPerRound;
  private long wakeupIntervalTicks;
  /** Entries evicted via idle eviction. */
  private long evictedCount = 0;
  private long lastScanCount = 0;
  private long roundStartCount = 0;
  private long roundCompleteCount = 0;
  private long roundAbortCount = 0;

  /**
   * @param eviction the eviction that stamps the entries with {@code stampClock}
   */
  public IdleScan(Scheduler scheduler, Eviction eviction, IdleStampClock stampClock) {
    this.scheduler = scheduler;
    this.clock = stampClock.getClock();
    this.eviction = eviction;
    this.roundTicks = stampClock.getRoundTicks();
    this.stampTicks = stampClock.getStepTicks();
    this.stampClock = stampClock;
    long now = clock.ticks();
    eviction.updateIdleScanClock(stampClock.insertStamp(now));
    EvictionMetrics metrics = eviction.getMetrics();
    synchronized (this) {
      scheduleIdleWakeup(now, metrics);
    }
  }

  /**
   * Wakeup every step to advance the idle stamp, after every scan time check whether a scan
   * round is needed. If there is enough eviction activity or the cache is empty, we need to do
   * nothing.
   */
  private void idleWakeup() {
    long now = updateStamp();
    EvictionMetrics metrics = eviction.getMetrics();
    synchronized (this) {
      long roundEndTicks = idleStartTicks + roundTicks;
      if (now < roundEndTicks) {
        scheduleWakeup(this::idleWakeup, now, Math.min(stampTicks, roundEndTicks - now));
        return;
      }
      long size = metrics.getSize();
      long scansSinceLastWakeup = metrics.getScanCount() - lastScanCount;
      boolean enoughScanActivity = scansSinceLastWakeup >= size;
      boolean empty = size == 0;
      if (empty || enoughScanActivity) {
        scheduleIdleWakeup(now, metrics);
        return;
      }
      startNewScanRound(now, metrics);
    }
  }

  private void scanWakeup() {
    assert roundStartTicks != IDLE;
    int extraScan;
    long now = updateStamp();
    EvictionMetrics metrics = eviction.getMetrics();
    synchronized (this) {
      lastWakeupTicks = now;
      long expectedScans =
        scansPerRound * (now - roundStartTicks) / roundTicks + roundStartScans;
      long remainingScans = roundStartScans + scansPerRound - expectedScans;
      extraScan = (int) (expectedScans - metrics.getScanCount());
      if (extraScan < -remainingScans || metrics.getSize() == 0) {
        scheduleIdleWakeup(now, metrics); return;
      }
      if (extraScan <= 0) { scheduleScanWakeup(now); return; }
      if (now >= roundStartTicks + roundTicks) {
        startNewScanRound(now, metrics);
        roundStartScans += extraScan;
      } else {
        scheduleScanWakeup(now);
      }
    }
    try {
      long count = eviction.evictIdleEntries(extraScan, stampClock.stamp(now));
      synchronized (this) {
        evictedCount += count;
      }
    } catch (CacheClosedException ignore) { }
  }

  /** With smaller or equal size do one wakeup per cache entry */
  static final int PRECISION_SIZE_THRESHOLD = 100;
  /** Usually do 100 wakeups per scan cycle */
  static final int REGULAR_WAKEUPS_PER_ROUND = 100;
  /** If caches are bigger, limit the amount of work in each wakeup and wakup more often */
  static final int MAX_SCAN_PER_WAKEUP = 50;

  /**
   * Interval depending on size and configuration. We wakeup 100 times per
   * scan round or more often either if size is small or very big.
   *
   * @return may return 0
   */
  static long calculateWakeupIntervalTicks(long roundTicks, long scansPerRound) {
    if (scansPerRound <= PRECISION_SIZE_THRESHOLD) {
      return roundTicks / scansPerRound;
    }
    long ticksThroughput = roundTicks / REGULAR_WAKEUPS_PER_ROUND;
    long ticksLimited = roundTicks / (scansPerRound / MAX_SCAN_PER_WAKEUP);
    return Math.min(ticksThroughput, ticksLimited);
  }

  private void startNewScanRound(long now, EvictionMetrics metrics) {
    if (roundStartTicks != IDLE) { roundCompleteCount++; }
    long size = metrics.getSize();
    assert size > 0;
    scansPerRound = size;
    roundStartCount++;
    lastWakeupTicks = roundStartTicks = now;
    roundStartScans = metrics.getScanCount();
    wakeupIntervalTicks =
      Math.max(1, Math.min(stampTicks, calculateWakeupIntervalTicks(roundTicks, scansPerRound)));
    scheduleScanWakeup(now);
  }

  /**
   * No scan round, wakeup every step to advance the idle stamp and check after one idle scan
   * time whether a round is needed.
   */
  private void scheduleIdleWakeup(long now, EvictionMetrics metrics) {
    if (roundStartTicks != IDLE) { roundAbortCount++; }
    roundStartTicks = IDLE;
    lastScanCount = metrics.getScanCount();
    idleStartTicks = now;
    scheduleWakeup(this::idleWakeup, now, stampTicks);
  }

  private void scheduleScanWakeup(long now) {
    scheduleWakeup(this::scanWakeup, now, wakeupIntervalTicks);
  }

  /**
   * Pass the idle stamp for inserts to the eviction, at each wakeup. Outside our lock, to
   * not interleave it with the eviction lock.
   *
   * @return the current time
   */
  private long updateStamp() {
    long now = clock.ticks();
    eviction.updateIdleScanClock(stampClock.insertStamp(now));
    return now;
  }

  private void scheduleWakeup(Runnable wakeup, long now, long delayTicks) {
    scheduleIgnoreException(scheduler, wakeup,
      Math.max(1, clock.ticksToMillisCeiling(delayTicks)));
  }

  /**
   * Schdule, but ignore when scheduler is closed. That happens when the cache is closed
   * concurrently. No more wakeups are needed anyway.
   */
  private static void scheduleIgnoreException(Scheduler scheduler,
                                              Runnable runnable,
                                              long delayMillis) {
    try {
      scheduler.schedule(runnable, delayMillis);
    } catch (RejectedExecutionException ignore) { }
  }

  @Override
  public void close(InternalCacheCloseContext closeContext) {
    closeContext.closeCustomization(scheduler, "scheduler for idle processing");
  }

  private int getIdleScanPercent() {
    return (int) ((lastWakeupTicks - roundStartTicks) * 100 / roundTicks);
  }

  @Override
  public synchronized String toString() {
    return "idleScanRoundStarted=" + roundStartCount +
      ", idleScanRoundCompleted=" + roundCompleteCount +
      ", idleScanRoundAbort=" + roundAbortCount +
      ", idleEvicted=" + evictedCount +
      ", idleScanPercent=" + (roundStartTicks == IDLE ? "IDLE" : getIdleScanPercent());
  }

}
