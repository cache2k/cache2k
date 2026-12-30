// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.internal.InternalCacheCloseContext;
import org.cache2k.core.eviction.AbstractEviction;
import org.cache2k.core.eviction.ColdStorage;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.eviction.EvictionFactory;
import org.cache2k.core.eviction.EvictionMetrics;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * Forwards eviction operations to segments based on the hash code.
 *
 * <p>Either a fixed number of segments, or segments that split when more threads insert at the
 * same time, in the style of extendible hashing: segment {@code i} of {@code n} splits into
 * {@code i} and {@code i + n} by the next bit of the hash, the routing array doubles if needed,
 * and a segment that did not split yet is in several slots of it. Routing stays
 * {@code hash & (length - 1)}. A split holds the structure lock of this object and the lock of
 * the segment. So do {@link #runLocked} and {@link #changeCapacity}, then no split runs under
 * them. They take the structure lock first; the split runs in the selection of an insert, which
 * holds the segment lock already, so it only tries the structure lock and never waits for it.
 *
 * @author Jens Wilke
 */
@SuppressWarnings("rawtypes")
public class SegmentedEviction implements Eviction {

  /** The routing and each segment once, replaced as a whole by a split */
  private static final class Segments {
    final Eviction[] route;
    final Eviction[] distinct;

    Segments(Eviction[] route, Eviction[] distinct) {
      this.route = route;
      this.distinct = distinct;
    }
  }

  private volatile Segments segments;
  /**
   * The largest peak of the inserts in flight of a segment, see {@link #peakInFlightRaised}.
   * Written by the segments under their own lock, without exclusion between them, only on a
   * rise; a lost update is corrected at the next rise.
   */
  private int peakInFlight;
  /** Held by a split, {@link #runLocked} and {@link #changeCapacity} */
  private final ReentrantLock structure = new ReentrantLock();
  /** Creates a segment with the given limit, {@code null} for a fixed number of segments */
  private final @Nullable LongFunction<Eviction> segmentFactory;
  /**
   * Capacity of all segments, for the limit of a segment by its depth. Guarded by the structure
   * lock.
   */
  private long total;

  /** A fixed number of segments, a power of two */
  public SegmentedEviction(Eviction[] segments) {
    this.segments = new Segments(segments, segments);
    segmentFactory = null;
    int depth = Integer.numberOfTrailingZeros(segments.length);
    for (int i = 0; i < segments.length; i++) {
      if (segments[i] instanceof AbstractEviction) {
        ((AbstractEviction) segments[i]).initRoute(this, false, depth, i);
      }
    }
  }

  /**
   * One segment that splits when the inserting threads ask for it.
   *
   * @param total the capacity of all segments
   * @param segmentFactory a new segment with the given limit
   */
  public SegmentedEviction(AbstractEviction first, long total,
                           LongFunction<Eviction> segmentFactory) {
    first.initRoute(this, true, 0, 0);
    Eviction[] one = new Eviction[]{first};
    this.segments = new Segments(one, one);
    this.total = total;
    this.segmentFactory = segmentFactory;
  }

  private Eviction route(int hash) {
    Eviction[] r = segments.route;
    return r[hash & (r.length - 1)];
  }

  @Override
  public boolean updateWeight(Entry e) {
    return route(e.intHash()).updateWeight(e);
  }

  @Override
  public boolean submitWithoutTriggeringEviction(Entry e, Object pendingEviction) {
    Eviction segment = route(e.intHash());
    assert pendingInSegment(pendingEviction, segment)
      : "evicted entries are removed in their own segment";
    return segment.submitWithoutTriggeringEviction(e, pendingEviction);
  }

  @Override
  public void completeEviction(int hashCodeHint, Object pendingEviction) {
    Eviction segment = route(hashCodeHint);
    assert pendingInSegment(pendingEviction, segment)
      : "evicted entries are removed in their own segment";
    segment.completeEviction(hashCodeHint, pendingEviction);
  }

  /**
   * For assertions: the evicted entries belong to the segment, see {@link Entry#hashCode}. A
   * segment with evicted entries outstanding does not split.
   */
  private boolean pendingInSegment(Object pendingEviction, Eviction segment) {
    if (!(pendingEviction instanceof Entry[])) { return true; }
    for (Entry e : (Entry[]) pendingEviction) {
      if (e != null && route(e.intHash()) != segment) { return false; }
    }
    return true;
  }

  @Override
  public void removeWithoutTriggeringEviction(Entry e, int reason) {
    route(e.intHash()).removeWithoutTriggeringEviction(e, reason);
  }

  @Override
  public boolean hasColdStorage() {
    return segments.distinct[0].hasColdStorage();
  }

  @Override
  public <K, V> long restoreFromColdStorage(Entry<K, V> stub,
                                            ColdStorage.Restore<K, V> restore, int clearCount) {
    return route(stub.intHash()).restoreFromColdStorage(stub, restore, clearCount);
  }

  @Override
  public <K, V> boolean releaseStub(Entry<K, V> stub, int clearCount) {
    return route(stub.intHash()).releaseStub(stub, clearCount);
  }

  /** The sum: a segment's own count may be off after a split, see {@code AbstractEviction} */
  @Override
  public long getStubCount() {
    long sum = 0;
    for (Eviction ev : segments.distinct) {
      sum += ev.getStubCount();
    }
    return sum;
  }

  @Override
  public void releaseFromColdStorage(@Nullable Object key, long hashCode, int address,
                                     int clearCount) {
    route(Entry.intHash(hashCode)).releaseFromColdStorage(key, hashCode, address, clearCount);
  }

  @Override
  public void dropColdStorage() {
    for (Eviction ev : segments.distinct) {
      ev.dropColdStorage();
    }
  }

  @Override
  public Object evictEventuallyBeforeInsertOnSegment(int hashCodeHint) {
    return route(hashCodeHint).evictEventuallyBeforeInsertOnSegment(hashCodeHint);
  }

  /**
   * Split the segment, called in its selection with its lock held. False if the structure lock
   * is busy, a later selection tries again.
   */
  public boolean trySplit(AbstractEviction segment) {
    if (!structure.tryLock()) {
      return false;
    }
    try {
      LongFunction<Eviction> factory = segmentFactory;
      assert factory != null;
      segment.splitInLock(limit -> (AbstractEviction) factory.apply(limit), total,
        this::publish);
      return true;
    } finally {
      structure.unlock();
    }
  }

  /**
   * For testing: split the segment of the hash, if the bounds allow it and no chunk is
   * outstanding, otherwise at its next selection.
   */
  void splitForTesting(int hash) {
    ((AbstractEviction) route(hash)).splitForTesting();
  }

  /**
   * Puts the new segment of a split into the routing, with the structure lock and the lock of
   * the old segment held: a thread that waits for that lock routes again after it, see
   * {@link AbstractEviction#splitInLock}.
   */
  private void publish(AbstractEviction added) {
    assert structure.isHeldByCurrentThread();
    Segments s = segments;
    int depth = added.getDepth();
    Eviction[] route;
    if ((1 << depth) > s.route.length) {
      route = new Eviction[1 << depth];
      for (int i = 0; i < route.length; i++) {
        route[i] = s.route[i & (s.route.length - 1)];
      }
    } else {
      route = s.route.clone();
    }
    int mask = (1 << depth) - 1;
    int index = added.getRouteIndex();
    for (int i = 0; i < route.length; i++) {
      if ((i & mask) == index) {
        route[i] = added;
      }
    }
    Eviction[] distinct = Arrays.copyOf(s.distinct, s.distinct.length + 1);
    distinct[s.distinct.length] = added;
    segments = new Segments(route, distinct);
  }

  @Override
  public void evictEventuallyBeforeInsert() {
    for (Eviction ev : segments.distinct) {
      ev.evictEventuallyBeforeInsert();
    }
  }

  @Override
  public void evictEventually() {
    for (Eviction ev : segments.distinct) {
      ev.evictEventually();
    }
  }

  /**
   * Scan all segments for idlers. Maybe a round robin approach is more
   * efficient.
   */
  @Override
  public long evictIdleEntries(int maxScan, int stamp) {
    Eviction[] distinct = segments.distinct;
    int maxScanPerSegment = maxScan / distinct.length + 1;
    long evictedCount = 0;
    for (Eviction ev : distinct) {
      evictedCount += ev.evictIdleEntries(maxScanPerSegment, stamp);
    }
    return evictedCount;
  }

  @Override
  public void updateIdleScanClock(int stamp) {
    for (Eviction ev : segments.distinct) {
      ev.updateIdleScanClock(stamp);
    }
  }

  @Override
  public Eviction getSegment(int intHash) {
    return route(intHash);
  }

  /** Each segment once */
  @Override
  public Eviction[] getSegments() {
    return segments.distinct;
  }

  @Override
  public long removeAll() {
    long count = 0;
    for (Eviction ev : segments.distinct) {
      count += ev.removeAll();
    }
    return count;
  }

  @Override
  public void close(InternalCacheCloseContext closeContext) {
    for (Eviction ev : segments.distinct) {
      ev.close(closeContext);
    }
  }

  /** Holds the structure lock, so the segments do not change while all are locked */
  @Override
  public <T> T runLocked(Supplier<T> j) {
    structure.lock();
    try {
      return runLocked(segments.distinct, 0, j);
    } finally {
      structure.unlock();
    }
  }

  private static <T> T runLocked(Eviction[] distinct, int idx, Supplier<T> j) {
    if (idx == distinct.length) {
      return j.get();
    }
    return distinct[idx].runLocked(() -> runLocked(distinct, idx + 1, j));
  }

  @Override
  public void checkIntegrity(IntegrityState integrityState) {
    Eviction[] distinct = segments.distinct;
    for (int i = 0; i < distinct.length; i++) {
      integrityState.group("eviction" + i);
      distinct[i].checkIntegrity(integrityState);
    }
  }

  @Override
  public EvictionMetrics getMetrics() {
    Eviction[] distinct = segments.distinct;
    EvictionMetrics[] metrics = new EvictionMetrics[distinct.length];
    for (int i = 0; i < metrics.length; i++) {
      metrics[i] = distinct[i].getMetrics();
    }
    return sum(metrics);
  }

  /** A segment's peak of the inserts in flight rose, called with its lock held */
  public void peakInFlightRaised(int peak) {
    if (peak > peakInFlight) {
      peakInFlight = peak;
    }
  }

  @Override
  public int getPeakInFlightWithoutLock() {
    return peakInFlight;
  }

  @Override
  public EvictionMetrics getMetricsLocked() {
    Eviction[] distinct = segments.distinct;
    EvictionMetrics[] metrics = new EvictionMetrics[distinct.length];
    for (int i = 0; i < metrics.length; i++) {
      metrics[i] = distinct[i].getMetricsLocked();
    }
    return sum(metrics);
  }

  private static EvictionMetrics sum(EvictionMetrics[] metrics) {
    long sum = 0;
    for (EvictionMetrics m : metrics) { sum += m.getSize(); }
    long size = sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getNewEntryCount(); }
    long newEntryCount = sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getRemovedCount(); }
    long removedCnt = sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getVirginRemovedCount(); }
    long virginRemovedCnt = sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getExpiredRemovedCount(); }
    long expiredRemovedCnt = sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getEvictedCount(); }
    long evictedCount = sum;
    sum = 0; for (EvictionMetrics m : metrics) {
      long v = m.getMaxSize();
      if (v == Long.MAX_VALUE) { sum = v; break; }
      sum += v;
    }
    long maxSize = sum < -1 ? -1 : sum;
    sum = 0; for (EvictionMetrics m : metrics) {
      long v = m.getMaxWeight();
      if (v == Long.MAX_VALUE) { sum = v; break; }
      sum += v;
    }
    long maxWeight = sum < -1 ? -1 : sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getTotalWeight(); }
    long totalWeight = sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getEvictedWeight(); }
    long evictedWeight = sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getScanCount(); }
    long scanCount = sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getEvictionRunningCount(); }
    int evictionRunningCount = (int) sum;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getInFlight(); }
    int inFlight = (int) sum;
    int maxPeak = 0;
    for (EvictionMetrics m : metrics) {
      maxPeak = Math.max(maxPeak, m.getPeakInFlight());
    }
    int peakInFlight = maxPeak;
    sum = 0; for (EvictionMetrics m : metrics) { sum += m.getSkippedCount(); }
    long skippedCount = sum;
    return new EvictionMetrics() {
      @Override public long getSize() { return size; }
      @Override public long getNewEntryCount() { return newEntryCount; }
      @Override public long getRemovedCount() { return removedCnt; }
      @Override public long getVirginRemovedCount() { return virginRemovedCnt; }
      @Override public long getExpiredRemovedCount() { return expiredRemovedCnt; }
      @Override public long getEvictedCount() { return evictedCount; }
      @Override public long getMaxSize() { return maxSize; }
      @Override public long getMaxWeight() { return maxWeight; }
      @Override public long getTotalWeight() { return totalWeight; }
      @Override public long getEvictedWeight() { return evictedWeight; }
      @Override public int getEvictionRunningCount() { return evictionRunningCount; }
      @Override public long getScanCount() { return scanCount; }
      @Override public int getInFlight() { return inFlight; }
      @Override public int getPeakInFlight() { return peakInFlight; }
      @Override public long getSkippedCount() { return skippedCount; }
    };
  }

  @Override
  public boolean isWeigherPresent() {
    return segments.distinct[0].isWeigherPresent();
  }

  /**
   * The limit of a segment: the capacity divided by the segments, with splitting segments by
   * the depth of the segment, as segments of different depth exist side by side.
   */
  @Override
  public void changeCapacity(long entryCountOrWeight) {
    structure.lock();
    try {
      changeCapacityLocked(entryCountOrWeight);
    } finally {
      structure.unlock();
    }
  }

  private void changeCapacityLocked(long entryCountOrWeight) {
    Eviction[] distinct = segments.distinct;
    if (segmentFactory == null) {
      long limitPerSegment = isWeigherPresent() ?
        EvictionFactory.determineMaxWeight(entryCountOrWeight, distinct.length) :
        EvictionFactory.determineMaxSize(entryCountOrWeight, distinct.length);
      for (Eviction ev : distinct) {
        ev.changeCapacity(limitPerSegment);
      }
      return;
    }
    total = entryCountOrWeight;
    for (Eviction ev : distinct) {
      int depth = ((AbstractEviction) ev).getDepth();
      ev.changeCapacity(EvictionFactory.determineMaxSize(entryCountOrWeight, 1 << depth));
    }
  }

  @Override
  public String toString() {
    Eviction[] distinct = segments.distinct;
    StringBuilder sb  = new StringBuilder();
    for (int i = 0; i < distinct.length; i++) {
      if (i > 0) { sb.append(", "); }
      sb.append("eviction").append(i).append("=(");
      sb.append(distinct[i].toString());
      sb.append(')');
    }
    return sb.toString();
  }

  @Override
  public String toStringLocked() {
    Eviction[] distinct = segments.distinct;
    StringBuilder sb  = new StringBuilder();
    for (int i = 0; i < distinct.length; i++) {
      if (i > 0) { sb.append(", "); }
      sb.append("eviction").append(i).append("=(");
      sb.append(distinct[i].toStringLocked());
      sb.append(')');
    }
    return sb.toString();
  }

}
