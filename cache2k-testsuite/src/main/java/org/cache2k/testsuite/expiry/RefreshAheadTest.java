// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.expiry;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheEntry;
import org.cache2k.api.expiry.ExpiryPolicy;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.api.expiry.LoadContext;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.api.io.LoadExceptionInfo;
import org.cache2k.api.io.ResiliencePolicy;
import org.cache2k.pinpoint.ExceptionCollector;
import org.cache2k.pinpoint.ExpectedException;
import org.cache2k.testsuite.support.AbstractCacheTester;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;
import static org.cache2k.pinpoint.Await.acquirePermit;

/**
 * @author Jens Wilke
 */
public class RefreshAheadTest<K, V> extends AbstractCacheTester<K, V> {

  @Override
  protected Cache2kBuilder<K, V> provideBuilder() {
    return provideBuilderWithSimulatedClock();
  }

  long refreshInterval = 1234;
  final AtomicInteger loadRequests = new AtomicInteger(0);

  /** Start time of reload or refresh */
  final AtomicLong reloadTime = new AtomicLong();
  /** Start time of first reload or refresh */
  final AtomicLong firstReloadTime = new AtomicLong();

  <K, V> Cache2kBuilder<K, V> setupTimerLag0(Cache2kBuilder<K, V> b) {
    return b
      .loader(key -> {
        loadRequests.incrementAndGet();
        return (V) key;
      })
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
    init(b -> setupTimerLag0(b).refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT));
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
    // if sharp is enabled expiry happens by time comparison
    await("is expired (but maybe still in cache)", () -> !containsKey(k0));
    // check that entry is removed from cache and expiry task was run
    await("is expired and removed from cache", () -> asMap().size() == 0);
    assertThat(loadRequests.get()).isEqualTo(2);
    loadRequests.set(0);
    get(k0);
    sleep(refreshInterval);
    await("second load and refresh", () -> loadRequests.get() == 2);
    waitForEntryOperationCompleted(k0);
    get(k0);
    // make sure that touch happened within refresh probation period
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

  /**
   * A refresh executor may run the refresh in the calling thread, here the timer thread.
   * The timer event must not submit the refresh holding the entry lock, otherwise the load
   * runs under the lock and an assertion in {@code EntryAction.completeProcessCallbacks} fails.
   */
  @Test
  public void refreshExecutorRunsInCallingThread() {
    init(b -> setupTimerLag0(b)
      .refreshExecutor(Runnable::run)
      .refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT));
    get(k0);
    sleep(refreshInterval);
    await("initial load and refresh", () -> loadRequests.get() == 2);
    get(k0);
    assertThat(loadRequests.get())
      .as("refreshed value is a hit")
      .isEqualTo(2);
  }

  final AtomicInteger rejectedRefreshes = new AtomicInteger();

  void rejectRefresh(Runnable command) {
    rejectedRefreshes.incrementAndGet();
    throw new RejectedExecutionException();
  }

  /**
   * The refresh executor rejects the refresh at the expiry time, the entry expires.
   */
  @Test
  public void refreshRejectedAtExpiryTimeExpires() {
    init(b -> setupTimerLag0(b)
      .refreshExecutor(this::rejectRefresh)
      .refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT));
    get(k0);
    sleep(refreshInterval);
    await("is expired and removed from cache", () -> asMap().size() == 0);
    assertThat(rejectedRefreshes.get()).isEqualTo(1);
    assertThat(loadRequests.get())
      .as("only the initial load")
      .isEqualTo(1);
  }

  /**
   * The refresh is due before the expiry time and the refresh executor rejects it. The entry
   * stays until its expiry time.
   */
  @Test
  public void refreshRejectedBeforeExpiryTimeKeepsEntryUntilExpiry() {
    refreshRejectedBeforeExpiryTime(false);
  }

  /**
   * Like {@link #refreshRejectedBeforeExpiryTimeKeepsEntryUntilExpiry()} with sharp expiry,
   * the expiry time is stored differently.
   */
  @Test
  public void refreshRejectedBeforeExpiryTimeSharp() {
    refreshRejectedBeforeExpiryTime(true);
  }

  void refreshRejectedBeforeExpiryTime(boolean sharp) {
    long refreshAhead = refreshInterval / 2;
    init(b -> setupTimerLag0(b)
      .sharpExpiry(sharp)
      .refreshExecutor(this::rejectRefresh)
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
          return ctx.getExpiryTime() - refreshAhead;
        }

        @Override
        public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
          return 0;
        }
      }));
    long t0 = now();
    get(k0);
    sleep(refreshAhead + 1);
    if (now() < t0 + refreshInterval) {
      assertThat(containsKey(k0))
        .as("not expired after the rejected refresh")
        .isTrue();
    }
    sleep(refreshInterval);
    await("is expired and removed from cache", () -> asMap().size() == 0);
    assertThat(rejectedRefreshes.get()).isEqualTo(1);
    assertThat(loadRequests.get())
      .as("only the initial load")
      .isEqualTo(1);
  }

  /**
   * Without statistics the load completion time is still needed for the refresh ahead policy.
   */
  @Test
  public void checkLegacyPolicyStatisticsDisabled() {
    init(b -> setupTimerLag0(b)
      .disableStatistics(true)
      .refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT));
    checkLegacyRefreshAheadPolicyBehavior();
  }

  @Test
  public void checkLegacyPolicyWithDifferentSetup() {
    init(b -> simpleSetup(b).refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT));
    checkLegacyRefreshAheadPolicyBehavior();
  }

  @Test
  public void checkPolicyCallForInitialLoad() throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    ExceptionCollector collector = new ExceptionCollector();
    AtomicLong t0 = new AtomicLong();
    init(b -> setupTimerLag0((b))
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
          try {
            assertThat(ctx.isRefreshAhead()).isFalse();
            assertThat(ctx.wasAccessed()).isFalse();
            assertThat(ctx.getStartTime()).isGreaterThanOrEqualTo(t0.get());
            assertThat(ctx.getCompletedTime()).isGreaterThanOrEqualTo(ctx.getStartTime());
            assertThat(ctx.getCurrentTime()).isEqualTo(ctx.getCompletedTime());
            assertThat(ctx.getExpiryTime()).isEqualTo(ctx.getStartTime() + refreshInterval);
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return ctx.getExpiryTime();
        }

        @Override
        public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
          try {
            assertThat(ctx.isRefreshAhead()).isFalse();
            assertThat(ctx.wasAccessed()).isFalse();
            assertThat(ctx.getStartTime()).isGreaterThanOrEqualTo(t0.get());
            assertThat(ctx.getCompletedTime()).isGreaterThanOrEqualTo(ctx.getStartTime());
            assertThat(ctx.getCurrentTime()).isEqualTo(ctx.getCompletedTime());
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
    acquirePermit(semaphore);
    acquirePermit(semaphore);
    collector.assertNoException();
  }

  @Test
  public void checkPolicyCallForRefresh() throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    ExceptionCollector collector = new ExceptionCollector();
    AtomicLong t0 = new AtomicLong();
    AtomicBoolean firstCallIsInitialLoad = new AtomicBoolean(true);
    init(b -> setupTimerLag0((b))
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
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
        public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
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
    acquirePermit(semaphore);
    acquirePermit(semaphore);
    collector.assertNoException();
  }

  /**
   * After a load exception {@link RefreshAheadPolicy#refreshAheadTimeAfterException} is called
   * with the exception info, the regular methods are not called.
   */
  public void checkContextOnLoadException(boolean exceptionCached) throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    ExceptionCollector collector = new ExceptionCollector();
    Cache2kBuilder<K, V> builder = provideBuilder();
    setupTimerLag0(builder);
    builder
      .loader(key -> { throw new ExpectedException(); })
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
          collector.exception(new AssertionError("not called after an exception"));
          return ExpiryTimeValues.ETERNAL;
        }
        @Override
        public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
          collector.exception(new AssertionError("not called after an exception"));
          return 0;
        }
        @Override
        public long refreshAheadTimeAfterException(LoadContext<K, V, Object> ctx,
                                                   LoadExceptionInfo<K, V> info) {
          try {
            if (!exceptionCached) {
              fail("Expected to be not called since exception is not cached");
            }
            assertThat(info.getException()).isInstanceOf(ExpectedException.class);
            assertThat(info.getUntil()).isGreaterThan(0);
            assertThat(ctx.isExceptionSuppressed()).isFalse();
            assertThat(ctx.getKey()).isEqualTo(k0);
            assertThat(ctx.getCurrentEntry()).isNull();
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return ExpiryTimeValues.ETERNAL;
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
      acquirePermit(semaphore);
    }
    collector.assertNoException();
  }

  @Test
  public void checkContextOnSuppressedLoadException() throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    ExceptionCollector collector = new ExceptionCollector();
    AtomicInteger loadCount = new AtomicInteger();
    init(b -> setupTimerLag0(b)
      .expiryPolicy((key, value, startTime, currentEntry) -> ExpiryTimeValues.ETERNAL )
      .loader(key -> { if (loadCount.getAndIncrement() > 0 ) {
        throw new ExpectedException();
      }
        return v0;
      })
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
          try {
            assertThat(loadCount.get()).as("only for the successful load").isEqualTo(1);
            assertThat(ctx.getKey()).isEqualTo(k0);
            assertThat(ctx.getValue()).isEqualTo(v0);
            assertThat(ctx.isExceptionSuppressed()).isFalse();
            assertThat(ctx.getCurrentEntry()).isNull();
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return ExpiryTimeValues.ETERNAL;
        }
        @Override
        public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
          collector.exception(new AssertionError("not called, no refresh time requested"));
          return 0;
        }
        @Override
        public long refreshAheadTimeAfterException(LoadContext<K, V, Object> ctx,
                                                   LoadExceptionInfo<K, V> info) {
          try {
            assertThat(loadCount.get()).isEqualTo(2);
            assertThat(info.getException()).isInstanceOf(ExpectedException.class);
            assertThat(ctx.isExceptionSuppressed()).isTrue();
            assertThat(ctx.getCurrentEntry().getValue())
              .as("previous value is kept")
              .isEqualTo(v0);
          } catch (Throwable err) {
            collector.exception(err);
          }
          semaphore.release();
          return ExpiryTimeValues.ETERNAL;
        }
      })
      .setup(this::resilienceCacheAndSuppressExceptions)
    );
    get(k0);
    reloadAll(Arrays.asList(k0));
    sleep(refreshInterval * 3);
    acquirePermit(semaphore);
    acquirePermit(semaphore);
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

  private void checkContextForRefresh(RefreshAheadPolicy.RefreshContext<K, V, Object> ctx, AtomicLong t0) {
    assertThat(ctx.isRefreshAhead()).isTrue();
    assertThat(ctx.wasAccessed()).isFalse();
    assertThat(ctx.getStartTime()).isGreaterThanOrEqualTo(t0.get());
    assertThat(ctx.getCompletedTime()).isGreaterThanOrEqualTo(ctx.getStartTime());
    assertThat(ctx.getCurrentTime()).isEqualTo(ctx.getCompletedTime());
    assertThat(ctx.getExpiryTime()).isEqualTo(ctx.getStartTime() + refreshInterval);
  }

  @Test
  public void checkPolicyCallForRefreshWithAccess() throws InterruptedException {
    Semaphore semaphore = new Semaphore(0);
    AtomicInteger callCount = new AtomicInteger(0);
    AtomicBoolean wasAccessed = new AtomicBoolean(false);
    init(b -> setupTimerLag0((b))
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
          if (callCount.get() == 1) {
            wasAccessed.set(ctx.wasAccessed());
            semaphore.release();
          }
          return ctx.getExpiryTime();
        }

        @Override
        public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
          callCount.incrementAndGet();
          return 0;
        }
      })
    );
    long t0 = now();
    get(k0);
    peek(k0);
    // make sure that peek was called before we do the refresh
    if (now() - t0 < refreshInterval) {
      sleep(refreshInterval * 3);
      acquirePermit(semaphore);
      assertThat(wasAccessed.get()).isTrue();
    }
  }

  /**
   * Policy that requests the refresh in the middle of the expiry interval.
   */
  <K, V> RefreshAheadPolicy<K, V, Object> refreshHalfWay(int accessCount) {
    return new RefreshAheadPolicy<K, V, Object>() {
      @Override
      public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
        return ctx.getExpiryTime() - refreshInterval / 2;
      }

      @Override
      public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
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
    // refresh time is at 1/2, timer lag is 300 millis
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
      public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
        if (ctx.isRefreshAhead()) {
          dataSeenOnRefresh.compareAndSet(null, ctx.getUserData());
        } else {
          ctx.setUserData("initial");
        }
        return ctx.getExpiryTime();
      }

      @Override
      public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
        return 0;
      }
    }));
    get(k0);
    sleep(refreshInterval);
    await("refresh", () -> dataSeenOnRefresh.get() != null);
    assertThat(dataSeenOnRefresh.get()).isEqualTo("initial");
  }

  /**
   * User data reads back what the policy set in the same call, on the initial load and on
   * the refresh. Before the first set there is no data.
   */
  @Test
  public void userDataReadBackAfterSet() {
    List<Object> seen = Collections.synchronizedList(new ArrayList<>());
    init(b -> simpleSetup(b).refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
      @Override
      public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
        seen.add(String.valueOf(ctx.getUserData()));
        ctx.setUserData(ctx.isRefreshAhead() ? "refresh" : "initial");
        seen.add(ctx.getUserData());
        return ctx.isRefreshAhead() ? ExpiryTimeValues.ETERNAL : ctx.getExpiryTime();
      }

      @Override
      public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
        return 0;
      }
    }));
    get(k0);
    sleep(refreshInterval);
    await("refresh", () -> seen.size() == 4);
    assertThat(seen).containsExactly("null", "initial", "initial", "refresh");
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
      // too late, refresh may have happened already
      return;
    }
    sleep(refreshInterval * 3);
    await("expires", () -> !containsKey(k0));
    assertThat(loadRequests.get()).isEqualTo(1);
  }

  /**
   * Minimum access count of 2: one access after the load is not enough for a refresh,
   * the entry expires.
   */
  @Test
  public void minimumAccessCount2_accessedOnce_noRefresh() {
    init(b -> simpleSetup(b).refreshAheadPolicy(refreshHalfWay(2)));
    long t0 = now();
    get(k0);
    get(k0);
    if (now() >= t0 + refreshInterval / 2) {
      // too late, access may have been after the refresh time
      return;
    }
    sleep(refreshInterval * 2);
    await("expires", () -> !containsKey(k0));
    assertThat(loadRequests.get()).isEqualTo(1);
  }

  /**
   * Minimum access count of 2: two accesses after the load trigger the refresh.
   */
  @Test
  public void minimumAccessCount2_accessedTwice_refresh() {
    init(b -> simpleSetup(b).refreshAheadPolicy(refreshHalfWay(2)));
    long t0 = now();
    get(k0);
    get(k0);
    get(k0);
    if (now() >= t0 + refreshInterval / 2) {
      // too late, access may have been after the refresh time
      return;
    }
    sleep(refreshInterval * 3 / 4);
    await("initial load and refresh", () -> loadRequests.get() >= 2);
    assertThat(firstReloadTime.get())
      .as("refresh started before expiry")
      .isLessThan(t0 + refreshInterval);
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
      // too late, second get was not before the expiry time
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
      final AtomicReference<@Nullable V> expiryValue = new AtomicReference<>();
      final AtomicReference<@Nullable V> refreshValue = new AtomicReference<>();

      @Override
      public long calculateExpiryTime(K key, @Nullable V value, long startTime,
                                      @Nullable CacheEntry<K, V> currentEntry) {
        expiryCalls.incrementAndGet();
        expiryValue.set(value);
        if (currentEntry != null) {
          firstReloadTime.compareAndSet(0, startTime);
        }
        return startTime + refreshInterval;
      }

      @Override
      public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
        refreshCalls.incrementAndGet();
        refreshValue.set(ctx.getValue());
        return ctx.getStartTime() + refreshInterval / 2;
      }

      @Override
      public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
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
    assertThat(policy.refreshValue.get())
      .as("both policies see the loaded value")
      .isEqualTo(policy.expiryValue.get())
      .isEqualTo(k0);
    sleep(refreshInterval * 3 / 4);
    await("initial load and refresh", () -> loadRequests.get() >= 2);
    assertThat(firstReloadTime.get())
      .as("refresh started before expiry")
      .isLessThan(t0 + refreshInterval);
    close();
    assertThat(policy.closeCalls.get()).isEqualTo(1);
  }

  /**
   * The policy sees key, loaded value and the entry before the load, like the expiry
   * policy. Reading the value of the current entry does not count as an access.
   */
  @Test
  public void policyGetsKeyValueAndCurrentEntry() {
    ExceptionCollector collector = new ExceptionCollector();
    AtomicInteger policyCalls = new AtomicInteger();
    init(b -> simpleSetup(b)
      .loader(key -> loadRequests.incrementAndGet() == 1 ? v0 : v1)
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
          try {
            assertThat(ctx.getKey()).isEqualTo(k0);
            if (!ctx.isRefreshAhead()) {
              assertThat(ctx.getValue()).isEqualTo(v0);
              assertThat(ctx.getCurrentEntry()).isNull();
            } else {
              assertThat(ctx.getValue()).isEqualTo(v1);
              CacheEntry<K, V> previous = ctx.getCurrentEntry();
              assertThat(previous).isNotNull();
              assertThat(previous.getKey()).isEqualTo(k0);
              assertThat(previous.getValue()).isEqualTo(v0);
              assertThat(ctx.wasAccessed())
                .as("reading the current entry is no access")
                .isFalse();
            }
          } catch (Throwable err) {
            collector.exception(err);
          }
          policyCalls.incrementAndGet();
          // refresh only once
          return ctx.isRefreshAhead() ? ExpiryTimeValues.ETERNAL : ctx.getExpiryTime();
        }

        @Override
        public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
          return 0;
        }
      }));
    assertThat(get(k0)).isEqualTo(v0);
    sleep(refreshInterval);
    await("initial load and refresh", () -> policyCalls.get() >= 2);
    collector.assertNoException();
  }

  /**
   * Cache exceptions until the refresh interval passed.
   */
  <K, V> Cache2kBuilder<K, V> cacheExceptionsForInterval(Cache2kBuilder<K, V> b) {
    return b.resiliencePolicy(new ResiliencePolicy<K, V>() {
      @Override
      public long suppressExceptionUntil(K key, LoadExceptionInfo<K, V> info,
                                         CacheEntry<K, V> cachedEntry) {
        return 0;
      }

      @Override
      public long retryLoadAfter(K key, LoadExceptionInfo<K, V> info) {
        return info.getLoadTime() + refreshInterval;
      }
    });
  }

  /**
   * By default, there is no refresh after a cached load exception. The exception expires
   * and the next request loads again.
   */
  @Test
  public void noRefreshAfterExceptionByDefault() {
    init(b -> cacheExceptionsForInterval(simpleSetup(b))
      .loader(key -> {
        loadRequests.incrementAndGet();
        throw new ExpectedException();
      })
      .refreshAheadPolicy(RefreshAheadPolicy.DEFAULT));
    assertThatCode(() -> get(k0))
      .getRootCause().isInstanceOf(ExpectedException.class);
    sleep(refreshInterval * 3);
    assertThat(loadRequests.get()).isEqualTo(1);
  }

  /**
   * Retry in the background when the exception expires, without an access.
   */
  @Test
  public void refreshAfterException() {
    init(b -> cacheExceptionsForInterval(simpleSetup(b))
      .loader(key -> {
        if (loadRequests.incrementAndGet() == 1) {
          throw new ExpectedException();
        }
        return v0;
      })
      .refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
          return ExpiryTimeValues.ETERNAL;
        }

        @Override
        public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
          return 0;
        }

        @Override
        public long refreshAheadTimeAfterException(LoadContext<K, V, Object> ctx,
                                                   LoadExceptionInfo<K, V> info) {
          return info.getUntil();
        }
      }));
    assertThatCode(() -> get(k0))
      .getRootCause().isInstanceOf(ExpectedException.class);
    await("retry in the background", () -> loadRequests.get() == 2);
  }

  /**
   * A refresh time of 0 is in the past, the refresh is done immediately.
   */
  @Test
  public void refreshTimeZeroRefreshesImmediately() {
    init(b -> simpleSetup(b).refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
      @Override
      public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
        return ctx.isRefreshAhead() ? ExpiryTimeValues.ETERNAL : 0;
      }

      @Override
      public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
        return 0;
      }
    }));
    long t0 = now();
    get(k0);
    await("immediate refresh", () -> loadRequests.get() == 2);
    assertThat(firstReloadTime.get())
      .as("refresh started before expiry")
      .isLessThan(t0 + refreshInterval);
  }

  /**
   * {@code refreshAhead(true)} uses {@link RefreshAheadPolicy#DEFAULT}: an entry not accessed
   * after the load is not refreshed. With {@link RefreshAheadPolicy#LEGACY_DEFAULT} it would
   * be refreshed once.
   */
  @Test
  public void refreshAheadFlagUsesDefaultPolicy() {
    init(b -> simpleSetup(b).refreshAhead(true));
    get(k0);
    sleep(refreshInterval * 2);
    await("expires", () -> !containsKey(k0));
    assertThat(loadRequests.get()).isEqualTo(1);
  }

  /**
   * {@link RefreshAheadPolicy#minimumAccessCount} is called after
   * {@link RefreshAheadPolicy#refreshAheadTime} and gets the refresh time: for an immediate
   * refresh not earlier than the current time, otherwise the returned time.
   */
  @Test
  public void minimumAccessCountGetsRefreshTime() {
    ExceptionCollector collector = new ExceptionCollector();
    List<String> calls = Collections.synchronizedList(new ArrayList<>());
    AtomicLong requestedTime = new AtomicLong();
    init(b -> simpleSetup(b).refreshAheadPolicy(new RefreshAheadPolicy<K, V, Object>() {
      @Override
      public long refreshAheadTime(RefreshContext<K, V, Object> ctx) {
        calls.add("refreshAheadTime");
        // immediate refresh after the initial load, half-way after the refresh
        long t = ctx.isRefreshAhead() ? ctx.getExpiryTime() - refreshInterval / 2 : 0;
        requestedTime.set(t);
        return t;
      }

      @Override
      public int minimumAccessCount(RefreshContext<K, V, Object> ctx, long refreshTime) {
        calls.add("minimumAccessCount");
        try {
          if (ctx.isRefreshAhead()) {
            assertThat(refreshTime).isEqualTo(requestedTime.get());
          } else {
            assertThat(refreshTime)
              .as("immediate refresh, not before current time")
              .isGreaterThanOrEqualTo(ctx.getCurrentTime());
          }
        } catch (Throwable err) {
          collector.exception(err);
        }
        // refresh immediately after the initial load, no further refresh after the refresh
        return ctx.isRefreshAhead() ? Integer.MAX_VALUE : 0;
      }
    }));
    get(k0);
    await("initial load and refresh", () -> calls.size() >= 4);
    assertThat(calls.subList(0, 4)).containsExactly(
      "refreshAheadTime", "minimumAccessCount", "refreshAheadTime", "minimumAccessCount");
    collector.assertNoException();
  }

}
