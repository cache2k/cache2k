// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.core.api.InternalCache;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.pinpoint.Await.awaitLatch;
import static org.cache2k.pinpoint.Await.joinThread;
import static org.cache2k.pinpoint.Await.waitFor;
import static org.junit.Assume.assumeTrue;

/**
 * With {@link EvictionLock#SKIP_WHEN_BUSY} an insert that finds the eviction lock busy skips the
 * selection, goes ahead and waits only at its submit. A later insert evicts the difference. The
 * flag is off by default, the test of the skip runs with {@code CACHE2K_EVICTION_SKIP=on}.
 */
@Category(FastTests.class)
public class SkipTest {

  @Test
  public void skipWhenBusy() throws Exception {
    assumeTrue(EvictionLock.SKIP_WHEN_BUSY);
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(100)
      .build();
    insertWhileLocked(cache);
    Eviction eviction = eviction(cache);
    assertThat(eviction.getMetrics().getSkippedCount()).isEqualTo(1);
    assertThat(eviction.getMetrics().getSize()).isEqualTo(101);
    cache.put(1001, 1);
    assertThat(eviction.getMetrics().getSize()).isEqualTo(100);
    assertThat(eviction.getMetrics().getInFlight()).isZero();
    cache.close();
  }

  @Test
  public void noSkipByDefault() throws Exception {
    assumeTrue(!EvictionLock.SKIP_WHEN_BUSY);
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(100)
      .build();
    insertWhileLocked(cache);
    Eviction eviction = eviction(cache);
    assertThat(eviction.getMetrics().getSkippedCount()).isZero();
    assertThat(eviction.getMetrics().getSize()).isEqualTo(100);
    cache.close();
  }

  @Test
  public void onOff() {
    List<String> warnings = new ArrayList<>();
    assertThat(EvictionLock.onOff(null, warnings::add)).isFalse();
    assertThat(EvictionLock.onOff(" ", warnings::add)).isFalse();
    assertThat(EvictionLock.onOff(" ON ", warnings::add)).isTrue();
    assertThat(EvictionLock.onOff("off", warnings::add)).isFalse();
    assertThat(warnings).isEmpty();
    assertThat(EvictionLock.onOff("yes", warnings::add)).isFalse();
    assertThat(warnings).hasSize(1);
  }

  @Test
  public void segmentPercent() {
    List<String> warnings = new ArrayList<>();
    assertThat(EvictionLock.percent(null, warnings::add))
      .isEqualTo(EvictionLock.DEFAULT_SEGMENT_PERCENT);
    assertThat(EvictionLock.percent(" ", warnings::add))
      .isEqualTo(EvictionLock.DEFAULT_SEGMENT_PERCENT);
    assertThat(EvictionLock.percent(" 150 ", warnings::add)).isEqualTo(150);
    assertThat(warnings).isEmpty();
    assertThat(EvictionLock.percent("0", warnings::add))
      .isEqualTo(EvictionLock.DEFAULT_SEGMENT_PERCENT);
    assertThat(EvictionLock.percent("many", warnings::add))
      .isEqualTo(EvictionLock.DEFAULT_SEGMENT_PERCENT);
    assertThat(warnings).hasSize(2);
  }

  @Test
  public void noSkipWithStrictEviction() throws Exception {
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(100)
      .strictEviction(true)
      .build();
    insertWhileLocked(cache);
    Eviction eviction = eviction(cache);
    assertThat(eviction.getMetrics().getSkippedCount()).isZero();
    assertThat(eviction.getMetrics().getSize()).isEqualTo(100);
    cache.close();
  }

  /**
   * Fill the cache, then insert while another thread holds the eviction lock. The insert waits,
   * at its submit if it skipped, otherwise at its selection.
   */
  private static void insertWhileLocked(Cache<Integer, Integer> cache) throws Exception {
    for (int i = 0; i < 100; i++) {
      cache.put(i, i);
    }
    Eviction eviction = eviction(cache);
    CountDownLatch held = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread holder = new Thread(() -> eviction.runLocked(() -> {
      held.countDown();
      try {
        awaitLatch(release);
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      }
      return null;
    }));
    holder.start();
    awaitLatch(held);
    Thread inserter = new Thread(() -> cache.put(1000, 1));
    inserter.start();
    waitFor("insert waits for the eviction lock",
      () -> inserter.isAlive() && inserter.getState() == Thread.State.WAITING);
    release.countDown();
    joinThread(holder);
    joinThread(inserter);
  }

  private static Eviction eviction(Cache<?, ?> cache) {
    return cache.requestInterface(InternalCache.class).getEviction();
  }

}
