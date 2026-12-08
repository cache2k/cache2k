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
import org.cache2k.expiry.ExpiryTimeValues;
import org.cache2k.expiry.RefreshAheadPolicy;
import org.cache2k.pinpoint.ExceptionCollector;
import org.cache2k.pinpoint.ExpectedException;
import org.cache2k.testing.SimulatedClock;
import org.cache2k.testsuite.support.AbstractCacheTester;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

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

  private void checkNeutral(Runnable neutral, boolean sharpExpiry) {
    within(refreshInterval)
      .perform(() -> {
          invoke(k0, entry -> entry.load());
          neutral.run();
        }
      )
      .expectMaybe(() -> {
        assertThat(containsKey(k0)).isTrue();
      });
    sleep(refreshInterval);
    checkExpired(sharpExpiry);
  }

  /**
   * Expect that entry is expired now for sharp expiry or
   * that entry will expiry soon.
   */
  private void checkExpired(boolean sharpExpiry) {
    if (sharpExpiry) {
      assertThat(containsKey(k0)).isFalse();
    } else {
      await(() -> !containsKey(k0));
    }
  }

  private void checkDoubleTouchRequired(Runnable touch, boolean sharpExpiry) {
    long t0 = now();
    get(k0);
    touch.run();
    if (now() >= t0 + refreshInterval) { return; }
    sleep(refreshInterval);
    checkExpired(sharpExpiry);
    sleep(refreshInterval);
    checkExpired(sharpExpiry);
    System.err.println(now());
    System.err.println("HUHU");
    t0 = now();
    if (now() >= t0 + refreshInterval) { return; }
    sleep(refreshInterval);
  }

  private void checkLegacyPolicy(Runnable touch, boolean sharpExpiry) {
    long t0 = now();
    get(k0);
    sleep(refreshInterval);
    sleep(refreshInterval);
    sleep(refreshInterval);
    await(() -> loadRequests.get() >= 2);
    checkExpired(sharpExpiry);
    checkExpired(sharpExpiry);
    System.err.println(now());
    System.err.println("HUHU");
    t0 = now();
    if (now() >= t0 + refreshInterval) { return; }
    sleep(refreshInterval);
  }

  /** Start time of reload or refresh */
  final AtomicLong reloadTime = new AtomicLong();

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
            assertThat(ctx.isLoad()).isTrue();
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
            assertThat(ctx.isLoad()).isTrue();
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
    assertThat(ctx.isLoad()).isTrue();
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

}
