// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.event.CacheEntryEvictedListener;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.pinpoint.Await.awaitLatch;
import static org.cache2k.pinpoint.Await.joinThread;
import static org.cache2k.pinpoint.Await.waitFor;

/**
 * The eviction skips an entry that is processing, here loading, and evicts another entry
 * instead.
 *
 * @see AbstractEviction#evictEventuallyBeforeInsertOnSegment(int)
 */
@Category(FastTests.class)
public class EvictionOfProcessingEntryTest {

  private static final int CAPACITY = 3;
  private static final int LOADING_KEY = 1;

  /**
   * With the evicted listener the cache is a wired cache and the eviction calls the
   * listener for each evicted entry.
   */
  @Test
  public void skipLoadingEntryWithListener() throws Exception {
    List<Integer> evicted = new CopyOnWriteArrayList<>();
    check(Cache2kBuilder.of(Integer.class, Integer.class)
      .addListener((CacheEntryEvictedListener<Integer, Integer>) (cache, entry) ->
        evicted.add(entry.getKey())), evicted);
  }

  @Test
  public void skipLoadingEntry() throws Exception {
    check(Cache2kBuilder.of(Integer.class, Integer.class), null);
  }

  private void check(Cache2kBuilder<Integer, Integer> builder, List<Integer> evicted)
    throws Exception {
    CountDownLatch loadStarted = new CountDownLatch(1);
    CountDownLatch releaseLoad = new CountDownLatch(1);
    Cache<Integer, Integer> cache = builder
      .entryCapacity(CAPACITY)
      .loader(key -> {
        if (key == LOADING_KEY) {
          loadStarted.countDown();
          awaitLatch(releaseLoad);
        }
        return key;
      })
      .build();
    try {
      AtomicReference<Integer> loaded = new AtomicReference<>();
      Thread loader = new Thread(() -> loaded.set(cache.get(LOADING_KEY)));
      loader.start();
      awaitLatch(loadStarted);
      for (int i = LOADING_KEY + 1; i <= CAPACITY * 2; i++) {
        cache.put(i, i);
      }
      assertThat(cache.asMap().size())
        .as("capacity is kept")
        .isLessThanOrEqualTo(CAPACITY);
      if (evicted != null) {
        waitFor("entries evicted", () -> evicted.size() >= CAPACITY);
        assertThat(evicted).as("loading entry is not evicted").doesNotContain(LOADING_KEY);
      }
      releaseLoad.countDown();
      joinThread(loader);
      assertThat(loaded.get()).isEqualTo(LOADING_KEY);
    } finally {
      releaseLoad.countDown();
      cache.close();
    }
  }

}
