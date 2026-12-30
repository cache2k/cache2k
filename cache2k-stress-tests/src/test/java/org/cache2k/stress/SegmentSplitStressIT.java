// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.api.AnyCache;
import org.cache2k.api.Cache;
import org.cache2k.api.IntCache;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.eviction.EvictionMetrics;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntConsumer;

import static java.lang.Runtime.getRuntime;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.core.eviction.AbstractEviction.MAXIMAL_CHUNK_SIZE;

/**
 * Inserts, removals, updates and reads of 4 threads while the eviction segments split: the
 * threads in flight ask for more segments, the splits happen while other threads insert into
 * the same segment and come with hashes that moved. Afterwards the integrity check of
 * {@link StressTestingBase#checkAndClose()} covers the routing of every entry.
 */
@Category(SlowTests.class)
public class SegmentSplitStressIT extends StressTestingBase {

  private static final int THREADS = 4;

  @Test
  public void objectKeys() {
    Cache<Integer, Integer> c = builder().entryCapacity(1000).build();
    cache = c;
    run(c);
    check(c, 1000);
  }

  /** Int keys: the eviction routes by the key itself, sequential keys spread perfectly */
  @Test
  public void intKeys() {
    IntCache<Integer> c = builder().entryCapacity(1000).buildForIntKey();
    cache = c.requestInterface(Cache.class);
    run(k -> c.put(k, k), c::remove, k -> c.computeIfAbsent(k, key -> key), c::get);
    check(c, 1000);
  }

  /** Unbounded: no eviction, the segments split nevertheless */
  @Test
  public void unbounded() {
    Cache<Integer, Integer> c = builder().entryCapacity(Long.MAX_VALUE).build();
    cache = c;
    run(c);
    assertThat(metrics(c).getInFlight()).isZero();
  }

  private static void run(Cache<Integer, Integer> c) {
    run(k -> c.put(k, k), c::remove, k -> c.computeIfAbsent(k, key -> key), c::get);
  }

  private static void run(IntConsumer put, IntConsumer remove, IntConsumer putIfAbsent,
                          IntConsumer get) {
    Runnable task = () -> {
      ThreadLocalRandom random = ThreadLocalRandom.current();
      for (int i = 0; i < 1000; i++) {
        int k = random.nextInt(10_000);
        int op = random.nextInt(10);
        if (op < 6) {
          put.accept(k);
        } else if (op < 7) {
          remove.accept(k);
        } else if (op < 8) {
          // several threads insert the same key, some find it present
          putIfAbsent.accept(k % 100);
        } else {
          get.accept(k);
        }
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.setTestTimeMillis(2000);
    tst.addTask(THREADS, task);
    tst.run();
  }

  private static void check(AnyCache<Integer, Integer> c, long capacity) {
    if (getRuntime().availableProcessors() > 1) {
      assertThat(c.requestInterface(InternalCache.class).getEviction().getSegments().length)
        .as("4 threads overlap and split the segments")
        .isGreaterThan(1);
    }
    EvictionMetrics metrics = metrics(c);
    assertThat(metrics.getInFlight()).as("every insert counted down").isZero();
    assertThat(metrics.getSize())
      .as("within the size bound")
      .isLessThanOrEqualTo(capacity +
        getRuntime().availableProcessors() * (MAXIMAL_CHUNK_SIZE / 2));
  }

  private static EvictionMetrics metrics(AnyCache<?, ?> c) {
    return c.requestInterface(InternalCache.class).getEviction().getMetrics();
  }

}
