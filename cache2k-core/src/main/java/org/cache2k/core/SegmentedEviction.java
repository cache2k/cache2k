// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.api.InternalCacheCloseContext;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.eviction.EvictionFactory;
import org.cache2k.core.eviction.EvictionMetrics;

import java.util.function.Supplier;

/**
 * Forwards eviction operations to segments based on the hash code.
 *
 * @author Jens Wilke
 */
@SuppressWarnings("rawtypes")
public class SegmentedEviction implements Eviction {

  private final Eviction[] segments;

  public SegmentedEviction(Eviction[] segments) {
    this.segments = segments;
  }

  @Override
  public boolean updateWeight(Entry e) {
    int hc = e.intHash();
    Eviction[] sgs = segments;
    int mask = sgs.length - 1;
    int idx = hc & mask;
    return sgs[idx].updateWeight(e);
  }

  @Override
  public boolean submitWithoutTriggeringEviction(Entry e, Object pendingEviction) {
    int hc = e.intHash();
    Eviction[] sgs = segments;
    int mask = sgs.length - 1;
    int idx = hc & mask;
    assert pendingInSegment(pendingEviction, mask, idx)
      : "evicted entries are removed in their own segment";
    return sgs[idx].submitWithoutTriggeringEviction(e, pendingEviction);
  }

  @Override
  public void completeEviction(int hashCodeHint, Object pendingEviction) {
    Eviction[] sgs = segments;
    int mask = sgs.length - 1;
    int idx = hashCodeHint & mask;
    assert pendingInSegment(pendingEviction, mask, idx)
      : "evicted entries are removed in their own segment";
    sgs[idx].completeEviction(hashCodeHint, pendingEviction);
  }

  /** For assertions: the evicted entries belong to the segment, see {@link Entry#hashCode} */
  private static boolean pendingInSegment(Object pendingEviction, int mask, int idx) {
    if (!(pendingEviction instanceof Entry[])) { return true; }
    for (Entry e : (Entry[]) pendingEviction) {
      if (e != null && (e.intHash() & mask) != idx) { return false; }
    }
    return true;
  }

  @Override
  public void removeWithoutTriggeringEviction(Entry e, int reason) {
    int hc = e.intHash();
    Eviction[] sgs = segments;
    int mask = sgs.length - 1;
    int idx = hc & mask;
    sgs[idx].removeWithoutTriggeringEviction(e, reason);
  }

  @Override
  public Object evictEventuallyBeforeInsertOnSegment(int hashCodeHint) {
    Eviction[] sgs = segments;
    int mask = sgs.length - 1;
    int idx = hashCodeHint & mask;
    return sgs[idx].evictEventuallyBeforeInsertOnSegment(hashCodeHint);
  }

  @Override
  public void evictEventuallyBeforeInsert() {
    for (Eviction ev : segments) {
      ev.evictEventuallyBeforeInsert();
    }
  }

  @Override
  public void evictEventually() {
    for (Eviction ev : segments) {
      ev.evictEventually();
    }
  }

  /**
   * Scan all segments for idlers. Maybe a round robin approach is more
   * efficient.
   */
  @Override
  public long evictIdleEntries(int maxScan, int stamp) {
    int maxScanPerSegment = maxScan / segments.length + 1;
    long evictedCount = 0;
    for (Eviction ev : segments) {
      evictedCount += ev.evictIdleEntries(maxScanPerSegment, stamp);
    }
    return evictedCount;
  }

  @Override
  public void updateIdleScanClock(int stamp) {
    for (Eviction ev : segments) {
      ev.updateIdleScanClock(stamp);
    }
  }

  @Override
  public Eviction getSegment(int intHash) {
    Eviction[] sgs = segments;
    return sgs[intHash & (sgs.length - 1)];
  }

  @Override
  public Eviction[] getSegments() {
    return segments;
  }

  @Override
  public long removeAll() {
    long count = 0;
    for (Eviction ev : segments) {
      count += ev.removeAll();
    }
    return count;
  }

  @Override
  public void close(InternalCacheCloseContext closeContext) {
    for (Eviction ev : segments) {
      ev.close(closeContext);
    }
  }

  @Override
  public <T> T runLocked(Supplier<T> j) {
    return runLocked(0, j);
  }

  private <T> T runLocked(int idx, Supplier<T> j) {
    if (idx == segments.length) {
      return j.get();
    }
    return segments[idx].runLocked(() -> runLocked(idx + 1, j));
  }

  @Override
  public void checkIntegrity(IntegrityState integrityState) {
    for (int i = 0; i < segments.length; i++) {
      integrityState.group("eviction" + i);
      segments[i].checkIntegrity(integrityState);
    }
  }

  @Override
  public EvictionMetrics getMetrics() {
    EvictionMetrics[] metrics = new EvictionMetrics[segments.length];
    for (int i = 0; i < metrics.length; i++) {
      metrics[i] = segments[i].getMetrics();
    }
    return sum(metrics);
  }

  @Override
  public EvictionMetrics getMetricsLocked() {
    EvictionMetrics[] metrics = new EvictionMetrics[segments.length];
    for (int i = 0; i < metrics.length; i++) {
      metrics[i] = segments[i].getMetricsLocked();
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
    return segments[0].isWeigherPresent();
  }

  @Override
  public void changeCapacity(long entryCountOrWeight) {
    long limitPerSegment = isWeigherPresent() ?
      EvictionFactory.determineMaxWeight(entryCountOrWeight, segments.length) :
      EvictionFactory.determineMaxSize(entryCountOrWeight, segments.length);
    for (Eviction ev : segments) {
      ev.changeCapacity(limitPerSegment);
    }
  }

  @Override
  public String toString() {
    StringBuilder sb  = new StringBuilder();
    for (int i = 0; i < segments.length; i++) {
      if (i > 0) { sb.append(", "); }
      sb.append("eviction").append(i).append("=(");
      sb.append(segments[i].toString());
      sb.append(')');
    }
    return sb.toString();
  }

  @Override
  public String toStringLocked() {
    StringBuilder sb  = new StringBuilder();
    for (int i = 0; i < segments.length; i++) {
      if (i > 0) { sb.append(", "); }
      sb.append("eviction").append(i).append("=(");
      sb.append(segments[i].toStringLocked());
      sb.append(')');
    }
    return sb.toString();
  }

}
