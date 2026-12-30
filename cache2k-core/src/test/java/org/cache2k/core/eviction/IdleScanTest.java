// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.core.internal.InternalConfig;
import org.cache2k.testing.SimulatedClock;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.AbstractCollection;
import java.util.Iterator;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.function.Supplier;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static org.cache2k.api.Cache2kBuilder.of;
import static org.cache2k.core.eviction.IdleScan.calculateWakeupIntervalTicks;
import static org.assertj.core.api.Assertions.*;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class IdleScanTest {

  static final long START_OFFSET_MILLIS = 1000;

  @Test
  public void zeroScanTime() {
    assertThatCode(() ->
      Cache2kBuilder.forUnknownTypes().idleScanTime(0, MILLISECONDS)
      ).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  public void scanningTooSlow() throws InterruptedException {
    SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    Cache<Integer, Integer> cache =
      Cache2kBuilder.of(Integer.class, Integer.class)
        .timeReference(clock)
        .scheduler(clock)
        .executor(clock.wrapExecutor(Runnable::run))
        .idleScanTime(1, TimeUnit.MILLISECONDS)
        .strictEviction(true)
        .loader(k -> k)
        .build();
    assertThat(cache.toString()).contains("IDLE");
    cache.put(1, 1);
    cache.put(2, 1);
    cache.put(3, 1);
    cache.put(4, 1);
    clock.sleep(1);
    assertThat(cache.toString()).contains("idleScanPercent=0");
    clock.sleep(1);
    clock.sleep(1);
    assertThat(cache.toString()).contains("IDLE");
  }

  @Test
  public void testIntervalCalculation() {
    assertThat(calculateWakeupIntervalTicks(1000, 10)).isEqualTo(100);
    assertThat(calculateWakeupIntervalTicks(1000, 1111)).isEqualTo(10);
    assertThat(calculateWakeupIntervalTicks(1000, 10_000)).isEqualTo(5);
  }

  /**
   * An empty cache stays idle. The wakeups run on the simulated clock, so they happen in every run.
   */
  @Test
  public void stayIdle() throws InterruptedException {
    SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    Cache<Integer, Integer> cache =
      Cache2kBuilder.of(Integer.class, Integer.class)
        .timeReference(clock)
        .scheduler(clock)
        .executor(clock.wrapExecutor(Runnable::run))
        .idleScanTime(1_000, TimeUnit.MILLISECONDS)
        .strictEviction(true)
        .loader(k -> k)
        .build();
    for (int i = 0; i < 5; i++) {
      assertThat(cache.toString()).contains("IDLE");
      clock.sleep(500);
    }
    cache.close();
  }

  /**
   * Eviction scans enough entries between two wakeups, so no idle scan round starts.
   */
  @Test
  public void stayIdleWithEvictionActivity() throws InterruptedException {
    SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    Cache<Integer, Integer> cache =
      Cache2kBuilder.of(Integer.class, Integer.class)
        .timeReference(clock)
        .scheduler(clock)
        .executor(clock.wrapExecutor(Runnable::run))
        .idleScanTime(1_000, TimeUnit.MILLISECONDS)
        .entryCapacity(10)
        .strictEviction(true)
        .build();
    for (int i = 0; i < 5; i++) {
      for (int k = 0; k < 100; k++) {
        cache.put(i * 100 + k, k);
      }
      clock.sleep(500);
      assertThat(cache.toString()).contains("IDLE");
    }
    cache.close();
  }

  @Test
  public void idleScanTwoRounds() throws InterruptedException, ExecutionException {
    SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    Cache<Integer, Integer> cache =
      of(Integer.class, Integer.class)
        .timeReference(clock)
        .scheduler(clock)
        .executor(clock.wrapExecutor(Runnable::run))
        .idleScanTime(1_000, MILLISECONDS)
        .strictEviction(true)
        .loader(k -> k)
        .build();
    cache.loadAll(range(1_000, 10)).get();
    clock.sleep(500);
    cache.loadAll(range(2_000, 10)).get();
    clock.sleep(500);
    assertThat(cache.asMap().size()).isEqualTo(20);
    clock.sleep(500);
    assertThat(cache.toString()).contains("idleScanPercent=50");
    assertThat(cache.asMap().size()).isEqualTo(10);
    clock.sleep(500);
    assertThat(cache.asMap().size()).isEqualTo(0);
    assertThat(cache.toString()).contains("idleScanRoundCompleted=1");
    cache.close();
  }

  /**
   * An entry that is read more often than the idle scan time is not evicted, also when it is
   * the only entry. After the reads stop it is evicted within one to two idle scan times, as
   * documented. See GitHub issue #206: the scan of the hot clock wrapped around to the entry
   * whose hit counter it had just reset and evicted it. The time until eviction was up to six
   * idle scan times, since a scan was counted twice and the scans at a round start were counted
   * for the new round, both made the scanner skip wakeups.
   */
  @Test
  public void accessedEntryStays() throws InterruptedException {
    accessedEntryStays(idleScanCache(() -> of(Integer.class, Integer.class)));
  }

  /**
   * As {@link #accessedEntryStays()}, with one eviction segment instead of two.
   */
  @Test
  public void accessedEntryStaysStrictEviction() throws InterruptedException {
    accessedEntryStays(idleScanCache(() ->
      of(Integer.class, Integer.class).strictEviction(true)));
  }

  private void accessedEntryStays(ClockAndCache t) throws InterruptedException {
    SimulatedClock clock = t.clock;
    Cache<Integer, Integer> cache = t.cache;
    cache.put(1, 1);
    for (int i = 0; i < 50; i++) {
      clock.sleep(100);
      assertThat(cache.get(1)).as("read 100ms ago, read " + i).isEqualTo(1);
    }
    clock.sleep(900);
    assertThat(cache.asMap().size()).as("not idle for one idle scan time").isEqualTo(1);
    clock.sleep(1_200);
    assertThat(cache.asMap().size()).as("evicted after reads stopped, %s", cache).isEqualTo(0);
    assertThat(cache.toString()).contains("idleEvicted=1");
    cache.close();
  }

  /**
   * Entries that are read stay, the others are evicted.
   */
  @Test
  public void accessedAndIdleEntries() throws InterruptedException {
    ClockAndCache t = idleScanCache(() -> of(Integer.class, Integer.class));
    SimulatedClock clock = t.clock;
    Cache<Integer, Integer> cache = t.cache;
    for (int i = 1; i <= 5; i++) {
      cache.put(i, i);
    }
    for (int i = 0; i < 50; i++) {
      clock.sleep(100);
      assertThat(cache.get(1)).as("read 100ms ago, read " + i).isEqualTo(1);
      assertThat(cache.get(2)).as("read 100ms ago, read " + i).isEqualTo(2);
    }
    assertThat(cache.asMap().keySet()).containsExactlyInAnyOrder(1, 2);
    cache.close();
  }

  /**
   * Read entries behind a block of idle entries stay. The idle entries leave the first round,
   * the round gets shorter, so the read entries are scanned once per round and not twice in a
   * short time at the round end and the start of the next round.
   */
  @Test
  public void readEntriesBehindIdleBlockStay() throws InterruptedException {
    int readKeys = 100;
    int idleKeys = 1_000;
    AtomicIntegerArray loads = new AtomicIntegerArray(readKeys);
    ClockAndCache t = idleScanCache(() -> of(Integer.class, Integer.class)
      .loader(k -> {
        loads.incrementAndGet(k);
        return k;
      }));
    SimulatedClock clock = t.clock;
    Cache<Integer, Integer> cache = t.cache;
    for (int k = readKeys; k < readKeys + idleKeys; k++) {
      cache.put(k, k);
    }
    for (int i = 0; i < 30; i++) {
      for (int k = 0; k < readKeys; k++) {
        cache.get(k);
      }
      clock.sleep(200);
    }
    for (int k = 0; k < readKeys; k++) {
      assertThat(loads.get(k))
        .as("key %d read every 200ms is not evicted, %s", k, cache)
        .isEqualTo(1);
    }
    assertThat(cache.asMap().size()).as("idle entries evicted").isEqualTo(readKeys);
    cache.close();
  }

  /**
   * An entry inserted during a scan round is not evicted in this round, also when all entries
   * are idle and the scan evicts them at once.
   */
  @Test
  public void insertStaysForTheRound() throws InterruptedException {
    ClockAndCache t = idleScanCache(() -> of(Integer.class, Integer.class));
    SimulatedClock clock = t.clock;
    Cache<Integer, Integer> cache = t.cache;
    for (int k = 0; k < 100; k++) {
      cache.put(k, k);
    }
    for (int i = 0; i < 20; i++) {
      clock.sleep(100);
      cache.put(1_000 + i, i);
      clock.sleep(100);
      assertThat(cache.containsKey(1_000 + i))
        .as("inserted 100ms ago, %s", cache)
        .isTrue();
    }
    cache.close();
  }

  private static ClockAndCache idleScanCache(
    Supplier<Cache2kBuilder<Integer, Integer>> builder) {
    SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    Cache<Integer, Integer> cache = builder.get()
      .timeReference(clock)
      .scheduler(clock)
      .executor(clock.wrapExecutor(Runnable::run))
      .idleScanTime(1_000, MILLISECONDS)
      .build();
    return new ClockAndCache(clock, cache);
  }

  private static class ClockAndCache {
    final SimulatedClock clock;
    final Cache<Integer, Integer> cache;

    ClockAndCache(SimulatedClock clock, Cache<Integer, Integer> cache) {
      this.clock = clock;
      this.cache = cache;
    }
  }

  /**
   * Idle scan with a segmented eviction, see {@link org.cache2k.core.SegmentedEviction}:
   * scan rounds start and scan in all segments.
   */
  @Test
  public void idleScanSegmented() throws InterruptedException, ExecutionException {
    SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    Cache<Integer, Integer> cache =
      of(Integer.class, Integer.class)
        .timeReference(clock)
        .scheduler(clock)
        .executor(clock.wrapExecutor(Runnable::run))
        .idleScanTime(1_000, MILLISECONDS)
        .with(InternalConfig.class, b -> b.evictionSegmentCount(2))
        .loader(k -> k)
        .build();
    assertThat(cache.toString()).contains("eviction1=");
    cache.loadAll(range(1_000, 10)).get();
    clock.sleep(500);
    cache.loadAll(range(2_000, 10)).get();
    clock.sleep(500);
    assertThat(cache.asMap().size()).isEqualTo(20);
    clock.sleep(1_000);
    assertThat(cache.asMap().size())
      .as("first entries are evicted after one idle scan round")
      .isLessThanOrEqualTo(10);
    clock.sleep(2_000);
    assertThat(cache.asMap().size()).isEqualTo(0);
    assertThat(cache.toString()).contains("idleScanRoundCompleted=");
    cache.close();
  }

  /**
   * Removed entries leave the scan, the others are evicted as without the removals.
   */
  @Test
  public void idleScanTwoRoundsWithRemovals() throws InterruptedException, ExecutionException {
    SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    Cache<Integer, Integer> cache =
      of(Integer.class, Integer.class)
        .timeReference(clock)
        .scheduler(clock)
        .executor(clock.wrapExecutor(Runnable::run))
        .idleScanTime(1_000, MILLISECONDS)
        .strictEviction(true)
        .loader(k -> k)
        .build();
    cache.loadAll(range(1_000, 10)).get();
    clock.sleep(500);
    cache.loadAll(range(2_000, 10)).get();
    clock.sleep(500);
    assertThat(cache.asMap().size()).isEqualTo(20);
    cache.removeAll(range(1_000, 10));
    clock.sleep(500);
    assertThat(cache.asMap().size()).isEqualTo(10);
    clock.sleep(500);
    assertThat(cache.asMap().size()).isEqualTo(0);
    cache.close();
  }

  static Iterable<Integer> range(int from, int count) {
    int to = from + count;
    assert from <= to;
    return new AbstractCollection<Integer>() {
      @Override
      public Iterator<Integer> iterator() {
        return new Iterator<Integer>() {
          int i = from;

          @Override
          public boolean hasNext() {
            return i < to;
          }

          @Override
          public Integer next() {
            return i++;
          }
        };
      }

      @Override
      public int size() {
        return count;
      }
    };
  }

}
