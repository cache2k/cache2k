package org.cache2k.testsuite.expiry;

/*-
 * #%L
 * cache2k testsuite on public API
 * %%
 * Copyright (C) 2000 - 2022 headissue GmbH, Munich
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import org.cache2k.Cache2kBuilder;
import org.cache2k.CacheEntry;
import org.cache2k.expiry.ExpiryPolicy;
import org.cache2k.expiry.ExpiryTimeValues;
import org.cache2k.expiry.RefreshAheadPolicy;
import org.cache2k.pinpoint.ExceptionCollector;
import org.cache2k.pinpoint.ExpectedException;
import org.cache2k.testing.SimulatedClock;
import org.cache2k.testsuite.support.AbstractCacheTester;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;

/**
 * @author Jens Wilke
 */
public class RefreshAheadTest<K, V> extends AbstractCacheTester<K, V> {

  @Override
  protected Cache2kBuilder<K, V> provideBuilder() {
    SimulatedClock clock = new SimulatedClock(true, 100000);
    setClock(clock);
    return super.provideBuilder()
      .executor(clock.wrapExecutor(ForkJoinPool.commonPool()))
      .loaderExecutor(clock.wrapExecutor(ForkJoinPool.commonPool()))
      .scheduler(clock);
  }

  long refreshInterval = 1234;
  final AtomicInteger loadRequests = new AtomicInteger(0);

  /** Start time of reload or refresh */
  final AtomicLong reloadTime = new AtomicLong();
  /** Start time of first reload or refresh */
  final AtomicLong firstReloadTime = new AtomicLong();

  <K, V> Cache2kBuilder<K, V> setupSharpTimerLag0(Cache2kBuilder<K, V> b) {
    return b
      .loader(key -> {
        loadRequests.incrementAndGet();
        return (V) key;
      })
      .sharpExpiry(true)
      .timerLag(0, TimeUnit.MILLISECONDS)
      .expiryPolicy((key, value, startTime, currentEntry) -> {
        if (currentEntry != null) {
          reloadTime.set(startTime);
        }
        return startTime + refreshInterval;
      });
  }

  @Test
  public void checkLegacyPolicy() {
    init(b -> setupSharpTimerLag0(b).refreshAhead(true));
    checkLegacyRefreshAheadPolicyBehavior();
  }

  /**
   * Tests the legacy refresh ahead behavior, which does always one refresh and then
   * no requires an access for the next refresh
   */
  void checkLegacyRefreshAheadPolicyBehavior() {
    get(k0);
    sleep(refreshInterval);
    await("initial load and refresh", () -> loadRequests.get() == 2);
    await("is expired (but maybe still in cache)", () -> !containsKey(k0));
    await("is expired and removed from cache", () -> asMap().size() == 0);
    assertThat(loadRequests.get()).isEqualTo(2);
    loadRequests.set(0);
    get(k0);
    sleep(refreshInterval);
    await("second load and refresh", () -> loadRequests.get() == 2);
    waitForEntryOperationCompleted(k0);
    get(k0);
    if (now() >= reloadTime.get() + refreshInterval) {
      return;
    }
    await("another refresh, since accessed", () -> loadRequests.get() == 3);
  }

  <K, V> Cache2kBuilder<K, V> simpleSetup(Cache2kBuilder<K, V> b) {
    return b
      .loader(key -> {
        loadRequests.incrementAndGet();
        return (V) key;
      })
      .timerLag(300, TimeUnit.MILLISECONDS)
      .expiryPolicy((key, value, startTime, currentEntry) -> {
        if (currentEntry != null) {
          reloadTime.set(startTime);
          firstReloadTime.compareAndSet(0, startTime);
        }
        return startTime + refreshInterval;
      });
  }

  @Test
  public void checkLegacyPolicyWithDifferentSetup() {
    init(b -> simpleSetup(b).refreshAhead(true));
    checkLegacyRefreshAheadPolicyBehavior();
  }

  @Test
  public void checkPolicyCallForInitialLoad() throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    ExceptionCollector collector = new ExceptionCollector();
    AtomicLong t0 = new AtomicLong();
    init(b -> setupSharpTimerLag0((b))
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(LoadContext<Object> ctx) {
          try {
            assertThat(ctx.isRefreshAhead()).isFalse();
            assertThat(ctx.wasAccessed()).isFalse();
            assertThat(ctx.getStartTime()).isGreaterThanOrEqualTo(t0.get());
            assertThat(ctx.getStopTime()).isGreaterThanOrEqualTo(ctx.getStartTime());
            assertThat(ctx.getCurrentTime()).isEqualTo(ctx.getStopTime());
            assertThat(ctx.getExpiryTime()).isEqualTo(ctx.getStartTime() + refreshInterval);
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return ctx.getExpiryTime();
        }

        @Override
        public int accessCount(LoadContext<Object> ctx) {
          try {
            assertThat(ctx.isRefreshAhead()).isFalse();
            assertThat(ctx.wasAccessed()).isFalse();
            assertThat(ctx.getStartTime()).isGreaterThanOrEqualTo(t0.get());
            assertThat(ctx.getStopTime()).isGreaterThanOrEqualTo(ctx.getStartTime());
            assertThat(ctx.getCurrentTime()).isEqualTo(ctx.getStopTime());
            assertThat(ctx.getExpiryTime()).isEqualTo(ctx.getStartTime() + refreshInterval);
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return 1;
        }
      })
    );
    t0.set(now());
    get(k0);
    semaphore.acquire();
    semaphore.acquire();
    collector.assertNoException();
  }

  @Test
  public void checkPolicyCallForRefresh() throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    ExceptionCollector collector = new ExceptionCollector();
    AtomicLong t0 = new AtomicLong();
    AtomicBoolean firstCallIsInitialLoad = new AtomicBoolean(true);
    init(b -> setupSharpTimerLag0((b))
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(LoadContext<Object> ctx) {
          if (firstCallIsInitialLoad.get()) {
            return ctx.getExpiryTime();
          }
          try {
            checkContextForRefresh(ctx, t0);
            semaphore.release();
            return ctx.getExpiryTime();
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return ctx.getExpiryTime();
        }

        @Override
        public int accessCount(LoadContext<Object> ctx) {
          if (firstCallIsInitialLoad.get()) {
            firstCallIsInitialLoad.set(false);
            return 0;
          }
          try {
            checkContextForRefresh(ctx, t0);
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return 0;
        }
      })
    );
    t0.set(now());
    get(k0);
    sleep(refreshInterval * 3);
    semaphore.acquire();
    semaphore.acquire();
    collector.assertNoException();
  }

  /**
   * Check {@link RefreshAheadPolicy.LoadContext#isLoadException()}
   */
  public void checkContextOnLoadException(boolean exceptionCached) throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    ExceptionCollector collector = new ExceptionCollector();
    Cache2kBuilder<K, V> builder = provideBuilder();
    setupSharpTimerLag0(builder);
    builder
      .loader(key -> { throw new ExpectedException(); })
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(LoadContext<Object> ctx) {
          try {
            if (!exceptionCached) {
              fail("Expected to be not called since exception is not cached");
            }
            assertThat(ctx.isLoadException()).isTrue();
            assertThat(ctx.isExceptionSuppressed()).isFalse();
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return ctx.getExpiryTime();
        }
        @Override
        public int accessCount(LoadContext<Object> ctx) {
          try {
            if (!exceptionCached) {
              fail("Expected to be not called since exception is not cached");
            }
            assertThat(ctx.isLoadException()).isTrue();
            assertThat(ctx.isExceptionSuppressed()).isFalse();
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return 0;
        }
      });
    if (exceptionCached) {
      builder.setup(this::resilienceCacheExceptions);
    }
    init(builder);
    assertThatCode(() -> get(k0))
      .getRootCause().isInstanceOf(ExpectedException.class);
    sleep(refreshInterval * 3);
    if (exceptionCached) {
      semaphore.acquire();
      semaphore.acquire();
    }
    collector.assertNoException();
  }

  @Test
  public void checkContextOnSuppressedLoadException() throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    ExceptionCollector collector = new ExceptionCollector();
    AtomicInteger loadCount = new AtomicInteger();
    init(b -> setupSharpTimerLag0(b)
      .expiryPolicy((key, value, startTime, currentEntry) -> ExpiryTimeValues.ETERNAL )
      .loader(key -> { if (loadCount.getAndIncrement() > 0 ) {
        throw new ExpectedException();
      }
        return v0;
      })
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(LoadContext<Object> ctx) {
          try {
            if (loadCount.get() == 1) {
              assertThat(ctx.isLoadException()).isFalse();
            } else {
              assertThat(ctx.isLoadException()).isTrue();
              assertThat(ctx.isExceptionSuppressed()).isTrue();
            }
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return Long.MAX_VALUE;
        }
        @Override
        public int accessCount(LoadContext<Object> ctx) {
          try {
            if (loadCount.get() == 1) {
              assertThat(ctx.isLoadException()).isFalse();
            } else {
              assertThat(ctx.isLoadException()).isTrue();
              assertThat(ctx.isExceptionSuppressed()).isTrue();
            }
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return 0;
        }
      })
      .setup(this::resilienceCacheAndSuppressExceptions)
    );
    get(k0);
    reloadAll(Arrays.asList(k0));
    sleep(refreshInterval * 3);
    semaphore.acquire();
    semaphore.acquire();
    semaphore.acquire();
    semaphore.acquire();
    assertThat(loadCount.get()).isEqualTo(2);
    collector.assertNoException();
  }

  @Test
  public void onLoadException_exceptionCached() throws InterruptedException {
    checkContextOnLoadException(true);
  }

  @Test
  public void onLoadException_exceptionNotCached() throws InterruptedException {
    checkContextOnLoadException(false);
  }

  private void checkContextForRefresh(RefreshAheadPolicy.LoadContext<Object> ctx, AtomicLong t0) {
    assertThat(ctx.isRefreshAhead()).isTrue();
    assertThat(ctx.wasAccessed()).isFalse();
    assertThat(ctx.getStartTime()).isGreaterThanOrEqualTo(t0.get());
    assertThat(ctx.getStopTime()).isGreaterThanOrEqualTo(ctx.getStartTime());
    assertThat(ctx.getCurrentTime()).isEqualTo(ctx.getStopTime());
    assertThat(ctx.getExpiryTime()).isEqualTo(ctx.getStartTime() + refreshInterval);
  }

  @Test
  public void checkPolicyCallForRefreshWithAccess() throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    AtomicInteger callCount = new AtomicInteger(0);
    AtomicBoolean wasAccessed = new AtomicBoolean(false);
    init(b -> setupSharpTimerLag0((b))
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(LoadContext<Object> ctx) {
          if (callCount.get() == 1) {
            wasAccessed.set(ctx.wasAccessed());
            semaphore.release();
          }
          return ctx.getExpiryTime();
        }

        @Override
        public int accessCount(LoadContext<Object> ctx) {
          callCount.incrementAndGet();
          return 0;
        }
      })
    );
    long t0 = now();
    get(k0);
    peek(k0);
    if (now() - t0 < refreshInterval) {
      sleep(refreshInterval * 3);
      semaphore.acquire();
      assertThat(wasAccessed.get()).isTrue();
    }
  }

  /**
   * Policy that requests the refresh in the middle of the expiry interval.
   */
  <K, V> RefreshAheadPolicy<K, V, Object> refreshHalfWay(int accessCount) {
    return new RefreshAheadPolicy<K, V, Object>() {
      @Override
      public long refreshAheadTime(LoadContext<Object> ctx) {
        return ctx.getExpiryTime() - refreshInterval / 2;
      }

      @Override
      public int accessCount(LoadContext<Object> ctx) {
        return accessCount;
      }
    };
  }

  /**
   * Refresh time before expiry time: a refresh is done before the entry expires.
   */
  @Test
  public void refreshBeforeExpiry() {
    init(b -> simpleSetup(b).refreshAheadPolicy(refreshHalfWay(0)));
    long t0 = now();
    get(k0);
    sleep(refreshInterval * 3 / 4);
    await("initial load and refresh", () -> loadRequests.get() >= 2);
    assertThat(firstReloadTime.get())
      .as("refresh started before expiry")
      .isLessThan(t0 + refreshInterval);
  }

  /**
   * Refresh time before expiry time, but access count is not reached. The entry is not
   * refreshed, but still expires.
   */
  @Test
  public void refreshBeforeExpiry_notAccessed_expires() {
    init(b -> simpleSetup(b).refreshAheadPolicy(refreshHalfWay(Integer.MAX_VALUE)));
    get(k0);
    sleep(refreshInterval * 2);
    await("expires", () -> !containsKey(k0));
    assertThat(loadRequests.get()).isEqualTo(1);
  }

  /**
   * User data set by the policy after the initial load is available when the policy
   * is called after the refresh.
   */
  @Test
  public void userDataKeptForRefresh() {
    AtomicReference<Object> dataSeenOnRefresh = new AtomicReference<>();
    init(b -> simpleSetup(b).refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
      @Override
      public long refreshAheadTime(LoadContext<Object> ctx) {
        if (ctx.isRefreshAhead()) {
          dataSeenOnRefresh.compareAndSet(null, ctx.getUserData());
        } else {
          ctx.setUserData("initial");
        }
        return ctx.getExpiryTime();
      }

      @Override
      public int accessCount(LoadContext<Object> ctx) {
        return 0;
      }
    }));
    get(k0);
    sleep(refreshInterval);
    await("refresh", () -> dataSeenOnRefresh.get() != null);
    assertThat(dataSeenOnRefresh.get()).isEqualTo("initial");
  }

  /**
   * The refresh ahead policy is only applied after a load. A put cancels a pending refresh.
   */
  @Test
  public void putCancelsRefresh() {
    init(b -> simpleSetup(b).refreshAheadPolicy(refreshHalfWay(0)));
    long t0 = now();
    get(k0);
    put(k0, v1);
    if (now() >= t0 + refreshInterval / 2) {
      return;
    }
    sleep(refreshInterval * 3);
    await("expires", () -> !containsKey(k0));
    assertThat(loadRequests.get()).isEqualTo(1);
  }

  public void checkTouchTwiceRequired() throws InterruptedException {
    init(b -> setupSharpTimerLag0(b));
    get(k0);
    sleep(refreshInterval);
    await("initial load and refresh", () -> loadRequests.get() == 2);
    await("expires", () -> !containsKey(k0));
    loadRequests.set(0);
    get(k0);
    sleep(refreshInterval);
    await("initial load and refresh", () -> loadRequests.get() == 2);
    get(k0);
    if (now() > reloadTime.get() + refreshInterval) { return; }
    assertThat(loadRequests).isEqualTo(2);
    await("another refresh, since accessed", () -> loadRequests.get() == 3);
  }

  /**
   * {@link RefreshAheadPolicy#DEFAULT}: the request that triggers the load does not count
   * as access, so an entry not accessed afterwards is not refreshed and expires.
   */
  @Test
  public void defaultPolicy_notAccessed_noRefresh() {
    init(b -> simpleSetup(b).refreshAheadPolicy(RefreshAheadPolicy.DEFAULT));
    get(k0);
    sleep(refreshInterval * 2);
    await("expires", () -> !containsKey(k0));
    assertThat(loadRequests.get()).isEqualTo(1);
  }

  /**
   * {@link RefreshAheadPolicy#DEFAULT}: one access after the load triggers the refresh at the
   * expiry time.
   */
  @Test
  public void defaultPolicy_accessed_refresh() {
    init(b -> simpleSetup(b).refreshAheadPolicy(RefreshAheadPolicy.DEFAULT));
    long t0 = now();
    get(k0);
    get(k0);
    if (now() >= t0 + refreshInterval) {
      return;
    }
    sleep(refreshInterval);
    await("refresh", () -> loadRequests.get() >= 2);
  }

  /**
   * Expiry and refresh time are calculated by the same class: the expiry is after the
   * refresh interval and the refresh is half-way. Each policy method is called, and
   * the instance is closed once when the cache is closed.
   */
  @Test
  public void expiryAndRefreshAheadPolicyInOneClass() {
    class ExpiryAndRefreshPolicy
      implements ExpiryPolicy<K, V>, RefreshAheadPolicy<K, V, Object>, AutoCloseable {
      final AtomicInteger expiryCalls = new AtomicInteger();
      final AtomicInteger refreshCalls = new AtomicInteger();
      final AtomicInteger closeCalls = new AtomicInteger();

      @Override
      public long calculateExpiryTime(K key, @Nullable V value, long startTime,
                                      @Nullable CacheEntry<K, V> currentEntry) {
        expiryCalls.incrementAndGet();
        if (currentEntry != null) {
          firstReloadTime.compareAndSet(0, startTime);
        }
        return startTime + refreshInterval;
      }

      @Override
      public long refreshAheadTime(LoadContext<Object> ctx) {
        refreshCalls.incrementAndGet();
        return ctx.getStartTime() + refreshInterval / 2;
      }

      @Override
      public int accessCount(LoadContext<Object> ctx) {
        return 0;
      }

      @Override
      public void close() {
        closeCalls.incrementAndGet();
      }
    }
    ExpiryAndRefreshPolicy policy = new ExpiryAndRefreshPolicy();
    init(b -> b
      .loader(key -> {
        loadRequests.incrementAndGet();
        return (V) key;
      })
      .timerLag(300, TimeUnit.MILLISECONDS)
      .expiryPolicy(policy)
      .refreshAheadPolicy(policy));
    long t0 = now();
    get(k0);
    assertThat(policy.expiryCalls.get()).isEqualTo(1);
    assertThat(policy.refreshCalls.get()).isEqualTo(1);
    sleep(refreshInterval * 3 / 4);
    await("initial load and refresh", () -> loadRequests.get() >= 2);
    assertThat(firstReloadTime.get())
      .as("refresh started before expiry")
      .isLessThan(t0 + refreshInterval);
    close();
    assertThat(policy.closeCalls.get()).isEqualTo(1);
  }

}
