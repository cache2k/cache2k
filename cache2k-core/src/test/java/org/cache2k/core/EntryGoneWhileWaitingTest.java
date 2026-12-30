// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.pinpoint.Await.waitFor;
import static org.cache2k.test.core.StaticUtil.enforceWiredCache;
import static org.cache2k.pinpoint.Await.awaitLatch;
import static org.cache2k.pinpoint.Await.joinThread;

/**
 * A get waits for the load of another thread, and the loaded value expires immediately, so the
 * entry is removed while the get waits. The get starts again with a new entry. Concurrent tests
 * get there only by chance.
 */
@Category(FastTests.class)
public class EntryGoneWhileWaitingTest extends TestingBase {

  /** Get of a heap cache, {@link HeapCache}. Not integer keys, these use {@link IntHeapCache} */
  @Test
  public void heapCache() throws Exception {
    check(builder(String.class, Integer.class), c -> c.get(KEY));
  }

  /** {@code getEntry} has its own loop in {@link HeapCache} */
  @Test
  public void heapCacheGetEntry() throws Exception {
    check(builder(String.class, Integer.class), c -> c.getEntry(KEY).getValue());
  }

  /** Get of a wired cache, {@link EntryAction} */
  @Test
  public void wiredCache() throws Exception {
    check(enforceWiredCache(builder(String.class, Integer.class)), c -> c.get(KEY));
  }

  private static void check(Cache2kBuilder<String, Integer> builder,
                            Function<Cache<String, Integer>, Integer> waitingGet)
    throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    AtomicInteger loads = new AtomicInteger();
    Cache<String, Integer> c = builder
      .loader(key -> {
        if (loads.getAndIncrement() == 0) {
          awaitLatch(release);
          return 0;
        }
        return 1;
      })
      .expiryPolicy((key, value, startTime, currentEntry) ->
        value == 0 ? ExpiryTimeValues.NOW : ExpiryTimeValues.ETERNAL)
      .build();
    try {
      CompletableFuture<Integer> first = CompletableFuture.supplyAsync(() -> c.get(KEY));
      waitFor("first load started", () -> loads.get() > 0);
      AtomicReference<Integer> second = new AtomicReference<>();
      Thread waiting = new Thread(() -> second.set(waitingGet.apply(c)));
      waiting.start();
      waitFor("get waits for load", () -> {
        assertThat(waiting.isAlive()).isTrue();
        return waiting.getState() == Thread.State.WAITING;
      });
      release.countDown();
      assertThat(first.get()).isEqualTo(0);
      joinThread(waiting);
      assertThat(second.get()).isEqualTo(1);
      assertThat(loads.get()).isEqualTo(2);
    } finally {
      c.close();
    }
  }

  private static final String KEY = "key";

}
