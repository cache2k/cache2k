// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheInfo;
import org.cache2k.core.internal.InternalConfig;
import org.cache2k.core.eviction.AbstractEviction;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.eviction.EvictionMetrics;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Splitting an eviction segment in two by the next bit of the hash, see
 * {@link SegmentedEviction}. Single threaded, the splits are requested by the test.
 */
@Category(FastTests.class)
public class SplitTest {

  @Test
  public void startsWithOneSegment() {
    Cache<Integer, Integer> cache = cache(1000);
    assertThat(eviction(cache)).isInstanceOf(SegmentedEviction.class);
    assertThat(segments(cache)).isEqualTo(1);
    fill(cache, 3000);
    assertThat(segments(cache)).as("one thread, no split").isEqualTo(1);
    cache.close();
  }

  @Test
  public void splitKeepsEntriesAndIntegrity() {
    Cache<Integer, Integer> cache = cache(1000);
    fill(cache, 3000);
    SegmentedEviction eviction = eviction(cache);
    eviction.splitForTesting(0);
    assertThat(segments(cache)).isEqualTo(2);
    checkIntegrity(cache, 1000);
    eviction.splitForTesting(0);
    assertThat(segments(cache)).isEqualTo(3);
    checkIntegrity(cache, 1000);
    assertThat(eviction.getSegment(1)).isSameAs(eviction.getSegment(3));
    assertThat(eviction.getSegment(0)).isNotSameAs(eviction.getSegment(2));
    fill(cache, 6000);
    checkIntegrity(cache, 1000);
    eviction.splitForTesting(1);
    assertThat(segments(cache)).isEqualTo(4);
    fill(cache, 9000);
    checkIntegrity(cache, 1000);
    long limits = 0;
    for (Eviction segment : eviction.getSegments()) {
      long limit = segment.getMetrics().getMaxSize();
      assertThat(limit).isEqualTo(250);
      assertThat(segment.getMetrics().getSize()).isPositive();
      limits += limit;
    }
    assertThat(limits).isEqualTo(1000);
    cache.close();
  }

  @Test
  public void splitBeforeLimitReached() {
    Cache<Integer, Integer> cache = cache(1000);
    fill(cache, 300);
    eviction(cache).splitForTesting(0);
    checkIntegrity(cache, 300);
    fill(cache, 5000);
    checkIntegrity(cache, 1000);
    cache.close();
  }

  @Test
  public void smallCacheStopsAtTwoSegments() {
    Cache<Integer, Integer> cache = cache(100);
    fill(cache, 300);
    SegmentedEviction eviction = eviction(cache);
    eviction.splitForTesting(0);
    assertThat(segments(cache)).isEqualTo(2);
    eviction.splitForTesting(0);
    eviction.splitForTesting(1);
    assertThat(segments(cache)).as("50 entries per segment, below 52").isEqualTo(2);
    checkIntegrity(cache, 100);
    cache.close();
  }

  @Test
  public void belowMinimumNotSplittable() {
    Cache<Integer, Integer> cache = cache(AbstractEviction.MIN_LIMIT_TO_SPLIT - 1);
    assertThat(cache.requestInterface(InternalCache.class).getEviction())
      .isNotInstanceOf(SegmentedEviction.class);
    cache.close();
  }

  /**
   * An insert without a chunk was counted in the old segment and ends after the split in the
   * new one: it counts down where it was counted.
   */
  @Test
  public void insertInFlightCrossesSplit() {
    Cache<Integer, Integer> cache = cache(1000);
    fill(cache, 100);
    SegmentedEviction eviction = eviction(cache);
    Object pending = eviction.evictEventuallyBeforeInsertOnSegment(1);
    assertThat(pending).isInstanceOf(AbstractEviction.class);
    eviction.splitForTesting(1);
    assertThat(eviction.getSegment(1)).isNotSameAs(pending);
    assertThat(eviction.getMetrics().getInFlight()).isEqualTo(1);
    eviction.completeEviction(1, pending);
    assertThat(eviction.getMetrics().getInFlight()).isZero();
    cache.close();
  }

  @Test
  public void changeCapacityByDepth() {
    Cache<Integer, Integer> cache = cache(1000);
    fill(cache, 3000);
    SegmentedEviction eviction = eviction(cache);
    eviction.splitForTesting(0);
    eviction.splitForTesting(0);
    cache.requestInterface(InternalCache.class).getEviction().changeCapacity(400);
    checkIntegrity(cache, 400);
    assertThat(eviction.getSegment(1).getMetrics().getMaxSize()).isEqualTo(200);
    assertThat(eviction.getSegment(0).getMetrics().getMaxSize()).isEqualTo(100);
    cache.close();
  }

  /**
   * The split through the inserts, without threads: two inserts in flight at once give a peak
   * of 2, so the segment asks for 2 × 200% = 4 segments. No chunk is outstanding below the
   * limit, so the second selection splits at once.
   */
  @Test
  public void twoInsertsInFlightSplit() {
    Cache<Integer, Integer> cache = cache(1000);
    fill(cache, 300);
    SegmentedEviction eviction = eviction(cache);
    Object first = eviction.evictEventuallyBeforeInsertOnSegment(0);
    Object second = eviction.evictEventuallyBeforeInsertOnSegment(0);
    assertThat(eviction.getMetrics().getPeakInFlight()).isEqualTo(2);
    assertThat(segments(cache)).isEqualTo(2);
    eviction.completeEviction(0, first);
    eviction.completeEviction(0, second);
    assertThat(eviction.getMetrics().getInFlight()).isZero();
    fill(cache, 600);
    assertThat(segments(cache)).as("4 segments for a peak of 2, not more").isEqualTo(4);
    checkIntegrity(cache, 600);
    cache.close();
  }

  /**
   * A thread that routed before the split calls the old segment with a hash that moved: the
   * selection, the submit and the removal are handed back to the router and end in the new
   * segment.
   */
  @Test
  public void staleRoutingHandsBack() {
    Cache<Integer, Integer> cache = cache(1000);
    fill(cache, 300);
    SegmentedEviction eviction = eviction(cache);
    Eviction old = eviction.getSegment(1);
    eviction.splitForTesting(1);
    Eviction moved = eviction.getSegment(1);
    assertThat(moved).isNotSameAs(old);
    Object pending = old.evictEventuallyBeforeInsertOnSegment(1);
    assertThat(pending).isSameAs(moved);
    Entry<Integer, Integer> e = freshEntry(cache);
    long sizeBefore = moved.getMetrics().getSize();
    old.submitWithoutTriggeringEviction(e, pending);
    assertThat(moved.getMetrics().getSize()).isEqualTo(sizeBefore + 1);
    old.removeWithoutTriggeringEviction(e, Eviction.REMOVED_VIRGIN);
    assertThat(moved.getMetrics().getSize()).isEqualTo(sizeBefore);
    checkIntegrity(cache, 300);
    cache.close();
  }

  /** The insert counted before the split, its submit after it in the new segment */
  @Test
  public void submitCrossesSplit() {
    Cache<Integer, Integer> cache = cache(1000);
    fill(cache, 300);
    SegmentedEviction eviction = eviction(cache);
    Object pending = eviction.evictEventuallyBeforeInsertOnSegment(1);
    eviction.splitForTesting(1);
    assertThat(eviction.getSegment(1)).isNotSameAs(pending);
    Entry<Integer, Integer> e = freshEntry(cache);
    eviction.submitWithoutTriggeringEviction(e, pending);
    assertThat(eviction.getMetrics().getInFlight()).isZero();
    eviction.removeWithoutTriggeringEviction(e, Eviction.REMOVED_VIRGIN);
    checkIntegrity(cache, 300);
    cache.close();
  }

  /** An insert that skipped the selection, see {@code EvictionTuning.SKIP_WHEN_BUSY} */
  @Test
  public void skippedInsert() {
    Cache<Integer, Integer> cache = cache(1000);
    fill(cache, 300);
    SegmentedEviction eviction = eviction(cache);
    eviction.completeEviction(1, AbstractEviction.SKIPPED);
    Entry<Integer, Integer> e = freshEntry(cache);
    eviction.submitWithoutTriggeringEviction(e, AbstractEviction.SKIPPED);
    assertThat(eviction.getMetrics().getSkippedCount()).isEqualTo(1);
    eviction.removeWithoutTriggeringEviction(e, Eviction.REMOVED_VIRGIN);
    checkIntegrity(cache, 300);
    cache.close();
  }

  /** A segment with evicted entries outstanding does not split, a later request does */
  @Test
  public void noSplitWhileChunkOutstanding() {
    Cache<Integer, Integer> cache = cache(100);
    fill(cache, 300);
    SegmentedEviction eviction = eviction(cache);
    Object chunk = eviction.evictEventuallyBeforeInsertOnSegment(0);
    assertThat(chunk).isInstanceOf(Entry[].class);
    eviction.splitForTesting(0);
    assertThat(segments(cache)).isEqualTo(1);
    eviction.completeEviction(0, chunk);
    eviction.splitForTesting(0);
    assertThat(segments(cache)).isEqualTo(2);
    checkIntegrity(cache, 100);
    cache.close();
  }

  /**
   * A busy segment, one insert holds a chunk while the second asks for the split, splits in
   * the next selection after the chunk was finished.
   */
  @Test
  public void busySegmentSplitsAtNextQuietSelection() {
    Cache<Integer, Integer> cache = cache(100);
    fill(cache, 300);
    SegmentedEviction eviction = eviction(cache);
    Object first = eviction.evictEventuallyBeforeInsertOnSegment(0);
    assertThat(first).isInstanceOf(Entry[].class);
    Object second = eviction.evictEventuallyBeforeInsertOnSegment(0);
    assertThat(eviction.getMetrics().getPeakInFlight()).isEqualTo(2);
    assertThat(segments(cache)).as("a chunk is outstanding").isEqualTo(1);
    eviction.completeEviction(0, first);
    eviction.completeEviction(0, second);
    assertThat(segments(cache)).isEqualTo(1);
    Object third = eviction.evictEventuallyBeforeInsertOnSegment(1);
    assertThat(segments(cache)).isEqualTo(2);
    assertThat(eviction.getMetrics().getInFlight()).isEqualTo(1);
    eviction.completeEviction(1, third);
    assertThat(eviction.getMetrics().getInFlight()).isZero();
    checkIntegrity(cache, 100);
    cache.close();
  }

  @Test
  public void unboundedSplits() {
    Cache<Integer, Integer> cache = cache(Long.MAX_VALUE);
    fill(cache, 300);
    SegmentedEviction eviction = eviction(cache);
    eviction.splitForTesting(0);
    eviction.splitForTesting(0);
    assertThat(segments(cache)).isEqualTo(3);
    assertThat(eviction.getSegment(0).getMetrics().getMaxSize()).isEqualTo(Long.MAX_VALUE);
    checkIntegrity(cache, 300);
    cache.close();
  }

  @Test
  public void atMostMaxSegments() {
    Cache<Integer, Integer> cache = cache(10_000);
    fill(cache, 3000);
    SegmentedEviction eviction = eviction(cache);
    for (int round = 0; round < 8; round++) {
      for (int slot = 0; slot < AbstractEviction.MAX_SEGMENTS; slot++) {
        eviction.splitForTesting(slot);
      }
    }
    assertThat(segments(cache)).isEqualTo(AbstractEviction.MAX_SEGMENTS);
    checkIntegrity(cache, 3000);
    cache.close();
  }

  /** The chunk size is the number of segments as a segment sees them, from 1000 entries on */
  @Test
  public void chunkSizeFromSegments() {
    Cache<Integer, Integer> cache = cache(10_000);
    fill(cache, 30_000);
    SegmentedEviction eviction = eviction(cache);
    assertThat(eviction.getSegment(0).toString()).as("one segment").contains("chunkSize=1,");
    eviction.splitForTesting(0);
    for (Eviction segment : eviction.getSegments()) {
      assertThat(segment.toString()).contains("chunkSize=2,");
    }
    eviction.splitForTesting(0);
    assertThat(eviction.getSegment(0).toString()).contains("chunkSize=4,");
    assertThat(eviction.getSegment(1).toString()).as("not split again").contains("chunkSize=2,");
    cache.close();
  }

  @Test
  public void chunkSizeFixedSegments() {
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .with(InternalConfig.class, b -> b.evictionSegmentCount(4))
      .entryCapacity(8000)
      .build();
    fill(cache, 20_000);
    Eviction eviction = cache.requestInterface(InternalCache.class).getEviction();
    assertThat(eviction.getSegments()).hasSize(4);
    for (Eviction segment : eviction.getSegments()) {
      assertThat(segment.toString()).contains("chunkSize=4,");
    }
    cache.close();
  }

  /** A new entry with the hash 1, in the segment of slot 1 after the first split */
  @SuppressWarnings("unchecked")
  private static Entry<Integer, Integer> freshEntry(Cache<Integer, Integer> cache) {
    HeapCache<Integer, Integer> heap =
      (HeapCache<Integer, Integer>) cache.requestInterface(InternalCache.class);
    Entry<Integer, Integer> e = heap.newEntry(1_000_001, 1L);
    assertThat(e.intHash()).isEqualTo(1);
    return e;
  }

  private static Cache<Integer, Integer> cache(long capacity) {
    return Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(capacity)
      .build();
  }

  /** Inserts and hits, so there are hot and cold entries and ghosts */
  private static void fill(Cache<Integer, Integer> cache, int count) {
    for (int i = 0; i < count; i++) {
      cache.put(i, i);
      cache.get(i / 2);
      cache.get(i % 97);
    }
  }

  private static SegmentedEviction eviction(Cache<?, ?> cache) {
    return (SegmentedEviction) cache.requestInterface(InternalCache.class).getEviction();
  }

  private static int segments(Cache<?, ?> cache) {
    Eviction eviction = cache.requestInterface(InternalCache.class).getEviction();
    return eviction.getSegments().length;
  }

  /**
   * Integrity, and the size: from capacity 1000 a chunk of entries is evicted at once, then the
   * size is below the limit by up to a chunk per segment.
   */
  private static void checkIntegrity(Cache<?, ?> cache, long expectedSize) {
    InternalCache<?, ?> internal = cache.requestInterface(InternalCache.class);
    InternalCacheInfo info = internal.getConsistentInfo();
    assertThat(info.getFailedIntegrityChecks()).isEmpty();
    EvictionMetrics metrics = internal.getEviction().getMetrics();
    long chunks = (long) AbstractEviction.MAXIMAL_CHUNK_SIZE * segments(cache);
    assertThat(metrics.getSize()).isBetween(expectedSize - chunks, expectedSize);
    assertThat(metrics.getInFlight()).isZero();
    assertThat(info.getSize()).isEqualTo(metrics.getSize());
  }

}
