// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.stress;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.io.AsyncCacheLoader;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import static java.util.Arrays.asList;
import static org.junit.Assert.*;

/**
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class AsyncLoaderStressTest {

  /**
   * Issue a reload and check whether the updated value is visible afterwards.
   */
  @Test
  public void testVisibility1() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
        .loader((AsyncCacheLoader<Integer, Integer>)
          (key, ctx, callback) -> ctx.getExecutor().execute(
            () -> callback.onLoadSuccess(key)
          )
        )
        .build();
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addExceptionalTask(() -> {
      Object obj = c.peek(1802);
      c.reloadAll(asList(1802, 4, 5)).get();
      Object obj2 = c.peek(1802);
      assertTrue(obj != obj2);
    });
    tst.setDoNotInterrupt(true);
    tst.run();
    c.close();
  }

  public void testCompletableFuture() {
    ThreadingStressTester tst = new ThreadingStressTester();
    Executor ex = Executors.newCachedThreadPool();
    tst.addExceptionalTask(() -> {
      CompletableFuture<Void> f = new CompletableFuture<>();
      ex.execute(() -> f.complete(null));
      f.get();
    });
    tst.run();
  }

}
