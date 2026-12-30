// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalConfig;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.pinpoint.Await.awaitLatch;
import static org.cache2k.pinpoint.Await.joinThread;

/**
 * The inserts in flight, between their selection and their end, see
 * {@link AbstractEviction#insertStarted()}: each insert counts down again, whatever path it takes.
 */
@Category(FastTests.class)
public class InFlightTest {

  @Test
  public void singleThreadFillAndLimit() {
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(100)
      .build();
    for (int i = 0; i < 300; i++) {
      cache.put(i, i);
      assertThat(metrics(cache).getInFlight()).isZero();
    }
    assertThat(metrics(cache).getPeakInFlight()).isEqualTo(1);
    cache.close();
  }

  @Test
  public void singleThreadUnbounded() {
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .with(InternalConfig.class, b -> b.evictionSegmentCount(1))
      .entryCapacity(Long.MAX_VALUE)
      .build();
    for (int i = 0; i < 100; i++) {
      cache.put(i, i);
    }
    assertThat(metrics(cache).getInFlight()).isZero();
    assertThat(metrics(cache).getPeakInFlight()).isEqualTo(1);
    cache.close();
  }

  /**
   * An insert that finds the key present ends without a submit, in
   * {@link Eviction#completeEviction}.
   */
  @Test
  public void endWithoutSubmit() {
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(100)
      .build();
    Eviction eviction = eviction(cache);
    Object noChunk = eviction.evictEventuallyBeforeInsertOnSegment(1);
    assertThat(noChunk).isInstanceOf(AbstractEviction.class);
    assertThat(eviction.getMetrics().getInFlight()).isEqualTo(1);
    eviction.completeEviction(1, noChunk);
    assertThat(eviction.getMetrics().getInFlight()).isZero();
    for (int i = 0; i < 100; i++) {
      cache.put(i, i);
    }
    Object chunk = eviction.evictEventuallyBeforeInsertOnSegment(1);
    assertThat(chunk).isInstanceOf(org.cache2k.core.Entry[].class);
    eviction.completeEviction(1, chunk);
    assertThat(eviction.getMetrics().getInFlight()).isZero();
    assertThat(eviction.getMetrics().getEvictionRunningCount()).isZero();
    cache.close();
  }

  @Test
  public void concurrentOneSegment() throws Exception {
    concurrent(1, 100);
  }

  @Test
  public void concurrentTwoSegments() throws Exception {
    concurrent(2, 1000);
  }

  private static void concurrent(int segments, long capacity) throws Exception {
    final int threadCount = 4;
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .with(InternalConfig.class, b -> b.evictionSegmentCount(segments))
      .entryCapacity(capacity)
      .build();
    CountDownLatch start = new CountDownLatch(1);
    List<Thread> threads = new ArrayList<>();
    for (int t = 0; t < threadCount; t++) {
      int offset = t * 100_000;
      Thread thread = new Thread(() -> {
        try {
          awaitLatch(start);
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
          return;
        }
        for (int i = 0; i < 20_000; i++) {
          cache.put(offset + i, i);
          cache.computeIfAbsent(i % 500, k -> k);
        }
      });
      thread.start();
      threads.add(thread);
    }
    start.countDown();
    for (Thread thread : threads) {
      joinThread(thread);
    }
    EvictionMetrics metrics = metrics(cache);
    assertThat(metrics.getInFlight()).isZero();
    assertThat(metrics.getPeakInFlight()).isBetween(1, threadCount);
    assertThat(cache.requestInterface(InternalCache.class).getConsistentInfo()
      .isIntegrityFailure()).isFalse();
    cache.close();
  }

  private static Eviction eviction(Cache<?, ?> cache) {
    return cache.requestInterface(InternalCache.class).getEviction();
  }

  private static EvictionMetrics metrics(Cache<?, ?> cache) {
    return eviction(cache).getMetrics();
  }

}
