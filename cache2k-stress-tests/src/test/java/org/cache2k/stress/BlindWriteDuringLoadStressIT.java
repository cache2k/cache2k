// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.event.CacheEntryCreatedListener;
import org.cache2k.api.io.AsyncCacheLoader;
import org.cache2k.api.io.CacheWriter;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Puts and removes do not wait for a running load, they neutralise it. Each key has one
 * writer thread, which puts increasing values and removes, other threads get with a loader.
 * After a put returns, a load that started before must not overwrite the value, and a load
 * cannot start, since the entry has fresh data.
 */
@Category(SlowTests.class)
public class BlindWriteDuringLoadStressIT extends StressTestingBase {

  private static final int KEYS = 3;
  private static final int LOADED = -1;

  private final AtomicLong loads = new AtomicLong();

  private static void spin() {
    int n = ThreadLocalRandom.current().nextInt(50);
    for (int i = 0; i < n; i++) {
      Thread.yield();
    }
  }

  private Integer load() {
    loads.incrementAndGet();
    spin();
    return LOADED;
  }

  @Test
  public void heap() {
    run(builder().loader(key -> load()).build());
  }

  @Test
  public void wired() {
    run(builder()
      .loader(key -> load())
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (c, e) -> { })
      .writer(new CacheWriter<Integer, Integer>() {
        @Override
        public void write(Integer key, Integer value) { spin(); }

        @Override
        public void delete(Integer key) { }
      })
      .build());
  }

  @Test
  public void wiredAsyncLoader() {
    Cache2kBuilder<Integer, Integer> b = builder();
    run(b
      .loader((AsyncCacheLoader<Integer, Integer>) (key, ctx, callback) ->
        ctx.getLoaderExecutor().execute(() -> callback.onLoadSuccess(load())))
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (c, e) -> { })
      .build());
  }

  private void run(Cache<Integer, Integer> c) {
    ThreadingStressTester tst = new ThreadingStressTester();
    for (int k = 0; k < KEYS; k++) {
      int key = k;
      int[] value = new int[1];
      tst.addTask(() -> {
        if (ThreadLocalRandom.current().nextInt(4) == 0) {
          c.remove(key);
          // a gap for a reader to start a load, which the next put meets; without it a run
          // with the slow put of the writer ended with no load at all
          spin();
          return;
        }
        int v = ++value[0];
        c.put(key, v);
        // a cache may evict an entry right after the put; the capacity of the builder,
        // StressTestingBase.DEFAULT_MAX_SIZE, is far above the KEYS, so nothing is evicted here
        assertThat(c.peek(key)).as("put value stays after put").isEqualTo(v);
        assertThat(c.get(key)).isEqualTo(v);
      });
    }
    tst.addTask(KEYS, () -> {
      int key = ThreadLocalRandom.current().nextInt(KEYS);
      assertThat(c.get(key)).isNotNull();
    });
    tst.run();
    assertThat(loads.get()).as("loads").isGreaterThan(0);
  }

}
