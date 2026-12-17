// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.Cache;
import org.cache2k.CacheEntry;
import org.cache2k.CacheException;
import org.cache2k.event.CacheEntryCreatedListener;
import org.cache2k.io.CacheLoaderException;
import org.cache2k.io.CacheWriter;
import org.cache2k.io.LoadExceptionInfo;
import org.cache2k.io.ResiliencePolicy;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Special cases of the entry processing in the wired cache, see {@link EntryAction}.
 */
@Category(FastTests.class)
public class WiredCacheEdgeTest extends TestingBase {

  /**
   * A cached load exception is not written by the writer.
   */
  @Test
  public void loadExceptionNotWritten() {
    AtomicInteger writes = new AtomicInteger();
    Cache<Integer, Integer> c = builder()
      .loader(key -> { throw new IllegalStateException("load"); })
      .resiliencePolicy(new ResiliencePolicy<Integer, Integer>() {
        @Override
        public long suppressExceptionUntil(Integer key,
                                           LoadExceptionInfo<Integer, Integer> loadExceptionInfo,
                                           CacheEntry<Integer, Integer> cachedEntry) {
          return 0;
        }

        @Override
        public long retryLoadAfter(Integer key,
                                   LoadExceptionInfo<Integer, Integer> loadExceptionInfo) {
          return loadExceptionInfo.getLoadTime() + 60_000;
        }
      })
      .writer(new CacheWriter<Integer, Integer>() {
        @Override
        public void write(Integer key, Integer value) {
          writes.incrementAndGet();
        }

        @Override
        public void delete(Integer key) { }
      })
      .build();
    assertThatCode(() -> c.get(1)).isInstanceOf(CacheLoaderException.class);
    assertThatCode(() -> c.get(1))
      .as("exception is cached")
      .isInstanceOf(CacheLoaderException.class);
    assertThat(writes.get()).isEqualTo(0);
  }

  /**
   * A put with a sharp expiry time from the expiry policy is counted as put.
   */
  @Test
  public void putWithSharpExpiryTime() {
    Cache<Integer, Integer> c = builder()
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { })
      .expiryPolicy((key, value, startTime, currentEntry) -> -(startTime + 60_000))
      .build();
    c.put(1, 1);
    assertThat(c.containsKey(1)).isTrue();
    assertThat(getInfo().getPutCount()).isEqualTo(1);
  }

  /**
   * The expiry policy throws for a put, the exception is propagated and nothing is stored.
   */
  @Test
  public void expiryPolicyExceptionOnPut() {
    Cache<Integer, Integer> c = builder()
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { })
      .expiryPolicy((key, value, startTime, currentEntry) -> {
        throw new IllegalStateException("expiry");
      })
      .build();
    assertThatCode(() -> c.put(1, 1)).hasRootCauseInstanceOf(IllegalStateException.class);
    assertThat(c.containsKey(1)).isFalse();
  }

  /**
   * The value is returned when the entry is fresh when the operation runs. In
   * {@code peek} this happens when another thread stores the value after the check
   * of the fast path.
   */
  @Test
  public void peekOperationOnFreshEntry() {
    Cache<Integer, Integer> c = builder()
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { })
      .build();
    c.put(1, 4711);
    WiredCache<Integer, Integer> wired = c.requestInterface(WiredCache.class);
    assertThat(wired.execute(1, wired.ops.peek(1))).isEqualTo(4711);
  }

  /**
   * Exceptions of a bulk operation are thrown in the calling thread the same way
   * for the synchronous and asynchronous path.
   */
  @Test
  public void propagateBulkException() {
    RuntimeException runtime = new IllegalStateException();
    assertThat(WiredCache.propagateBulkException(runtime)).isSameAs(runtime);
    CacheLoaderException loaderException = new CacheLoaderException(new IllegalStateException("load"));
    assertThat(WiredCache.propagateBulkException(loaderException)).isSameAs(loaderException);
    assertThatCode(() -> { throw WiredCache.propagateBulkException(new BulkExceptionTest.MyError()); })
      .isInstanceOf(BulkExceptionTest.MyError.class);
    Exception checked = new Exception();
    assertThat(WiredCache.propagateBulkException(checked))
      .isInstanceOf(CacheException.class)
      .hasCause(checked);
  }

  @Test
  public void awaitBulkOp() {
    CompletableFuture<Integer> failed = new CompletableFuture<>();
    failed.completeExceptionally(new IllegalStateException());
    assertThatCode(() -> WiredCache.awaitBulkOp(failed))
      .isInstanceOf(IllegalStateException.class);
    CompletableFuture<Integer> pending = new CompletableFuture<>();
    Thread.currentThread().interrupt();
    try {
      assertThatCode(() -> WiredCache.awaitBulkOp(pending))
        .isInstanceOf(CacheOperationInterruptedException.class);
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      Thread.interrupted();
    }
  }

}
