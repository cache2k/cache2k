// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.io.BulkCacheLoader;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.pinpoint.Await.waitFor;
import static org.cache2k.test.core.StaticUtil.enforceWiredCache;
import static org.cache2k.pinpoint.Await.awaitLatch;
import static org.cache2k.pinpoint.Await.joinThread;

/**
 * A bulk operation meets entries that other threads are loading. It starts the other entries,
 * then waits for the busy entries one by one, see {@link BulkAction}. Concurrent tests get there
 * only by chance.
 */
@Category(FastTests.class)
public class BulkWithProcessingEntriesTest extends TestingBase {

  @Test
  public void getAllWaitsForEntriesInLoad() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    AtomicInteger blockedLoads = new AtomicInteger();
    Cache<Integer, Integer> c = enforceWiredCache(builder())
      .bulkLoader((BulkCacheLoader<Integer, Integer>) keys -> {
        if (!keys.contains(2)) {
          blockedLoads.incrementAndGet();
          awaitLatch(release);
        }
        Map<Integer, Integer> map = new HashMap<>();
        keys.forEach(key -> map.put(key, key * 10));
        return map;
      })
      .build();
    try {
      CompletableFuture<Integer> load1 = CompletableFuture.supplyAsync(() -> c.get(1));
      CompletableFuture<Integer> load3 = CompletableFuture.supplyAsync(() -> c.get(3));
      waitFor("loads of 1 and 3 started", () -> blockedLoads.get() == 2);
      AtomicReference<Map<Integer, Integer>> result = new AtomicReference<>();
      Thread bulk = new Thread(() -> result.set(c.getAll(Arrays.asList(1, 2, 3))));
      bulk.start();
      waitFor("bulk waits for busy entry", () -> {
        assertThat(bulk.isAlive()).isTrue();
        return bulk.getState() == Thread.State.WAITING;
      });
      release.countDown();
      joinThread(bulk);
      assertThat(load1.get()).isEqualTo(10);
      assertThat(load3.get()).isEqualTo(30);
      assertThat(result.get()).containsEntry(1, 10).containsEntry(2, 20).containsEntry(3, 30);
      assertThat(blockedLoads.get()).isEqualTo(2);
    } finally {
      c.close();
    }
  }

}
