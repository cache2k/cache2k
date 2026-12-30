// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheEntry;
import org.cache2k.api.CacheException;
import org.cache2k.api.event.CacheEntryCreatedListener;
import org.cache2k.api.event.CacheEntryEvictedListener;
import org.cache2k.api.event.CacheEntryExpiredListener;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.api.io.CacheLoaderException;
import org.cache2k.api.io.CacheWriter;
import org.cache2k.api.io.LoadExceptionInfo;
import org.cache2k.api.io.ResiliencePolicy;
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

  /**
   * An explicit remove of an expired entry that is kept counts as remove, not as
   * expiry. The expiry is counted once, when the entry expired.
   */
  @Test
  public void removeExpiredKeptEntryCountsAsRemove() {
    Cache<Integer, Integer> c = builder()
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { })
      .keepDataAfterExpired(true)
      .build();
    c.put(1, 1);
    c.expireAt(1, ExpiryTimeValues.NOW);
    assertThat(getInfo().getExpiredCount()).isEqualTo(1);
    c.invoke(1, entry -> { entry.remove(); return null; });
    assertThat(getInfo().getRemoveCount()).isEqualTo(1);
    assertThat(getInfo().getExpiredCount()).isEqualTo(1);
    assertThat(c.asMap()).isEmpty();
  }

  /**
   * A loaded null with immediate expiry is kept expired. A following load exception is not
   * suppressed, since there is no value to return instead.
   */
  @Test
  public void exceptionNotSuppressedAfterExpiredNullValue() {
    exceptionNotSuppressedAfterExpiredNullValue(false);
  }

  @Test
  public void exceptionNotSuppressedAfterExpiredNullValueWired() {
    exceptionNotSuppressedAfterExpiredNullValue(true);
  }

  private void exceptionNotSuppressedAfterExpiredNullValue(boolean wired) {
    AtomicInteger loads = new AtomicInteger();
    org.cache2k.api.Cache2kBuilder<Integer, Integer> b = builder()
      .keepDataAfterExpired(true)
      .loader(key -> {
        if (loads.incrementAndGet() == 1) {
          return null;
        }
        throw new IllegalStateException("load");
      })
      .expiryPolicy((key, value, startTime, currentEntry) ->
        value == null ? ExpiryTimeValues.NOW : ExpiryTimeValues.ETERNAL)
      .resiliencePolicy(new ResiliencePolicy<Integer, Integer>() {
        @Override
        public long suppressExceptionUntil(Integer key,
                                           LoadExceptionInfo<Integer, Integer> loadExceptionInfo,
                                           CacheEntry<Integer, Integer> cachedEntry) {
          return loadExceptionInfo.getLoadTime() + 60_000;
        }

        @Override
        public long retryLoadAfter(Integer key,
                                   LoadExceptionInfo<Integer, Integer> loadExceptionInfo) {
          return loadExceptionInfo.getLoadTime() + 60_000;
        }
      });
    if (wired) {
      b.addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { });
    }
    Cache<Integer, Integer> c = b.build();
    assertThat(c.get(1)).isNull();
    assertThatCode(() -> c.get(1)).isInstanceOf(CacheLoaderException.class);
    assertThatCode(() -> c.get(1))
      .as("exception is cached")
      .isInstanceOf(CacheLoaderException.class);
    assertThat(loads.get()).isEqualTo(2);
  }

  /**
   * A duplicate callback of a completed async load is rejected and does not disturb another
   * load of the same entry that is in flight.
   */
  @Test
  public void duplicateAsyncCallbackDoesNotDisturbNextLoad() throws Exception {
    java.util.List<org.cache2k.api.io.AsyncCacheLoader.Callback<Integer>> callbacks =
      new java.util.concurrent.CopyOnWriteArrayList<>();
    Cache<Integer, Integer> c = builder()
      .loader((org.cache2k.api.io.AsyncCacheLoader<Integer, Integer>)
        (key, context, callback) -> callbacks.add(callback))
      .build();
    CompletableFuture<Void> first = c.reloadAll(java.util.Collections.singletonList(1));
    org.cache2k.pinpoint.Await.waitFor("first load started", () -> callbacks.size() == 1);
    callbacks.get(0).onLoadSuccess(1);
    first.get(60, java.util.concurrent.TimeUnit.SECONDS);
    assertThat(c.peek(1)).isEqualTo(1);
    CompletableFuture<Void> second = c.reloadAll(java.util.Collections.singletonList(1));
    org.cache2k.pinpoint.Await.waitFor("second load started", () -> callbacks.size() == 2);
    assertThatCode(() -> callbacks.get(0).onLoadSuccess(99))
      .as("duplicate callback of the first load")
      .isInstanceOf(IllegalStateException.class);
    assertThat(second.isDone()).isFalse();
    callbacks.get(1).onLoadSuccess(2);
    second.get(60, java.util.concurrent.TimeUnit.SECONDS);
    assertThat(c.peek(1)).isEqualTo(2);
  }

  /**
   * The entry state shows the action and its step while it processes the entry.
   */
  @Test
  public void entryStateShowsActionStep() throws Exception {
    java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
    java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
    Cache<Integer, Integer> c = builder()
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { })
      .loader(key -> {
        started.countDown();
        org.cache2k.pinpoint.Await.awaitLatch(release);
        return key;
      })
      .build();
    Thread t = new Thread(() -> c.get(1), "entryStateShowsActionStep");
    t.start();
    try {
      org.cache2k.pinpoint.Await.awaitLatch(started);
      assertThat(((org.cache2k.core.internal.InternalCache<Integer, Integer>) c).getEntryState(1))
        .contains("processing=action:LOAD,");
    } finally {
      release.countDown();
      org.cache2k.pinpoint.Await.joinThread(t);
    }
    assertThat(((org.cache2k.core.internal.InternalCache<Integer, Integer>) c).getEntryState(1))
      .doesNotContain("processing=");
  }

  /**
   * An exception set by an entry processor is not written by the writer.
   */
  @Test
  public void exceptionFromEntryProcessorNotWritten() {
    AtomicInteger writes = new AtomicInteger();
    Cache<Integer, Integer> c = builder()
      .writer(new CacheWriter<Integer, Integer>() {
        @Override
        public void write(Integer key, Integer value) {
          writes.incrementAndGet();
        }

        @Override
        public void delete(Integer key) { }
      })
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
          return ExpiryTimeValues.ETERNAL;
        }
      })
      .build();
    c.invoke(1, entry -> entry.setException(new IllegalStateException("set")));
    assertThat(writes.get()).isEqualTo(0);
    assertThat(c.peekEntry(1).getException()).isInstanceOf(IllegalStateException.class);
  }

  /**
   * The resilience policy throws for an exception set by an entry processor. The exception
   * of the policy is propagated, nothing is stored.
   */
  @Test
  public void resiliencePolicyExceptionOnSetException() {
    Cache<Integer, Integer> c = builder()
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { })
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
          throw new IllegalArgumentException("policy");
        }
      })
      .build();
    assertThatCode(() -> c.invoke(1, entry -> entry.setException(new IllegalStateException())))
      .hasRootCauseInstanceOf(IllegalArgumentException.class);
    assertThat(c.containsKey(1)).isFalse();
  }

  /**
   * An exception of a synchronous expiry listener, called when an entry processor expires
   * the entry, is propagated to the caller. The entry is expired anyway.
   */
  @Test
  public void expiryListenerExceptionPropagated() {
    Cache<Integer, Integer> c = builder()
      .addListener((CacheEntryExpiredListener<Integer, Integer>) (cache, entry) -> {
        throw new IllegalStateException("listener");
      })
      .build();
    c.put(1, 1);
    assertThatCode(() -> c.invoke(1, entry -> entry.setExpiryTime(ExpiryTimeValues.NOW)))
      .isInstanceOf(CacheException.class)
      .hasRootCauseInstanceOf(IllegalStateException.class);
    assertThat(c.containsKey(1)).isFalse();
  }

  /**
   * An exception of a synchronous eviction listener is logged, the operation that caused
   * the eviction completes.
   */
  @Test
  public void evictionListenerExceptionLogged() {
    AtomicInteger evictions = new AtomicInteger();
    Cache<Integer, Integer> c = builder()
      .entryCapacity(1)
      .addListener((CacheEntryEvictedListener<Integer, Integer>) (cache, entry) -> {
        evictions.incrementAndGet();
        throw new IllegalStateException("listener");
      })
      .build();
    c.put(1, 1);
    c.put(2, 2);
    assertThat(evictions.get()).isEqualTo(1);
    assertThat(c.asMap()).hasSize(1);
  }

}
