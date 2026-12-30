// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheManager;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheInfo;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.api.io.CacheLoader;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.pinpoint.TimeoutError;
import org.junit.After;
import org.junit.Rule;
import org.junit.rules.Timeout;

import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Base for the JUnit 4 stress tests, the part of {@code TestingBase} in cache2k-core that the
 * stress tests use, on the real clock. The cache under test is checked for integrity and
 * closed after each test.
 *
 * @author Jens Wilke
 */
public class StressTestingBase {

  /**
   * Timeout per test, set by the system property {@code org.cache2k.test.timeoutSeconds},
   * see the root pom.
   */
  @Rule
  public Timeout timeout = Timeout.builder()
    .withTimeout(Long.getLong("org.cache2k.test.timeoutSeconds", 120), TimeUnit.SECONDS)
    .withLookingForStuckThread(true)
    .build();

  public static final int DEFAULT_MAX_SIZE = 200;

  public static final int MINIMAL_LOADER_THREADS = 4;

  /**
   * Maximum time in millis we wait for an event to finish. Might need to be increased in
   * loaded environments, via the system property {@code org.cache2k.test.timeout}.
   */
  public static final long MAX_FINISH_WAIT_MILLIS =
    Long.getLong("org.cache2k.test.timeout", 60000);

  /**
   * Minimum amount of time that we expect to pass in waiting for an event.
   */
  public static final long MINIMAL_TICK_MILLIS = 3;

  private static final AtomicLong UNIQUE_NAME_COUNTER = new AtomicLong();

  /**
   * Separate thread pool for testing. The thread pool is limited, so we know when some tests
   * use an unexpected high amount of threads.
   */
  public static final Executor SHARED_EXECUTOR =
    new ThreadPoolExecutor(4, 8 * Runtime.getRuntime().availableProcessors(),
      21, TimeUnit.SECONDS,
      new SynchronousQueue<>(),
      daemonThreads("test-loader-pool"),
      new ThreadPoolExecutor.AbortPolicy());

  private final Executor loaderExecutor = new ExecutorWrapper();

  protected String cacheName;
  protected Cache cache;

  @After
  public void checkAndClose() {
    provideCache();
    if (cache == null) {
      return;
    }
    try {
      if (!cache.isClosed()) {
        InternalCacheInfo info = getInfo();
        assertThat(info.getInternalExceptionCount())
          .as("exception count = 0")
          .isEqualTo(0);
        getInternalCache().checkIntegrity();
      }
    } finally {
      cache.close();
      cache = null;
      cacheName = null;
    }
  }

  /**
   * Construct a simple build with int types.
   */
  protected Cache2kBuilder<Integer, Integer> builder() {
    return builder(Integer.class, Integer.class);
  }

  protected <K, T> Cache2kBuilder<K, T> builder(Class<K> k, Class<T> t) {
    closeCache();
    cacheName = getClass().getSimpleName() + "-" +
      Long.toString(UNIQUE_NAME_COUNTER.incrementAndGet(), 36);
    Cache2kBuilder<K, T> b = Cache2kBuilder.of(k, t)
      .name(cacheName)
      .entryCapacity(DEFAULT_MAX_SIZE)
      // reduce timer lag, otherwise tests waiting for refresh is run quite slow
      .timerLag(MINIMAL_TICK_MILLIS / 2, TimeUnit.MILLISECONDS)
      .loaderExecutor(loaderExecutor)
      .executor(ForkJoinPool.commonPool());
    applyAdditionalOptions(b);
    return b;
  }

  /**
   * Override to add options to each cache built by the test.
   */
  protected void applyAdditionalOptions(Cache2kBuilder b) { }

  protected <K, T> Cache<K, T> freshCache(
      Class<K> keyClass, Class<T> dataClass, CacheLoader g, long maxElements, int expiry) {
    Cache2kBuilder<K, T> b =
      builder(keyClass, dataClass)
        .setup(x -> { if (g != null) x.loader(g); })
        .setup(rb -> {
          if (expiry >= 0 && g != null) {
            rb.refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT);
          }
        });
    if (expiry < 0) {
      b.eternal(true);
    } else {
      b.expireAfterWrite(expiry, TimeUnit.SECONDS);
    }
    b.entryCapacity(maxElements);
    return cache = b.build();
  }

  protected Cache<Integer, Integer> freshCache(CacheLoader<Integer, Integer> g, long maxElements) {
    return freshCache(Integer.class, Integer.class, g, maxElements, 5 * 60);
  }

  /**
   * Find the cache by its name, if it was built via {@link #builder} and not assigned.
   */
  private void provideCache() {
    if (cache == null && cacheName != null) {
      cache = CacheManager.getInstance().getCache(cacheName);
    }
  }

  protected Cache getCache() {
    provideCache();
    assertThat(cache).as("cache is available").isNotNull();
    return cache;
  }

  protected void closeCache() {
    provideCache();
    if (cache != null) {
      cache.close();
    }
    cache = null;
    cacheName = null;
  }

  protected InternalCache getInternalCache() {
    return (InternalCache) getCache();
  }

  protected InternalCacheInfo getInfo() {
    return getInternalCache().getConsistentInfo();
  }

  public int countEntriesViaIteration() {
    int cnt = 0;
    for (Object ignored : ((Cache<?, ?>) getCache()).entries()) {
      cnt++;
    }
    return cnt;
  }

  /**
   * Milliseconds since epoch
   */
  public long ticks() {
    return TimeReference.DEFAULT.ticks();
  }

  /**
   * Wait at least for the specified amount of time.
   *
   * @throws RuntimeException if interrupted
   */
  public void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new RuntimeException("interrupted", ex);
    }
  }

  /**
   * Wait until the condition is true.
   *
   * @throws TimeoutError if the condition is not met within the timeout
   */
  public void await(long timeoutMillis, BooleanSupplier condition) {
    long t0 = System.currentTimeMillis();
    while (!condition.getAsBoolean()) {
      if (System.currentTimeMillis() - t0 > timeoutMillis) {
        throw new TimeoutError(Duration.ofMillis(timeoutMillis));
      }
      sleep(1);
    }
  }

  public void await(BooleanSupplier condition) {
    await(MAX_FINISH_WAIT_MILLIS, condition);
  }

  public static class IdentIntSource implements CacheLoader<Integer, Integer> {

    @Override
    public Integer load(Integer o) {
      return o;
    }

  }

  private static ThreadFactory daemonThreads(String prefix) {
    AtomicInteger counter = new AtomicInteger();
    return r -> {
      Thread t = new Thread(r, prefix + "-" + counter.incrementAndGet());
      t.setDaemon(true);
      return t;
    };
  }

  /**
   * Wrap shared executor to make sure that at least {@value MINIMAL_LOADER_THREADS} are
   * available for each test.
   */
  static class ExecutorWrapper implements Executor {

    volatile Executor fallBackExecutor = null;

    Executor getFallBack() {
      if (fallBackExecutor == null) {
        fallBackExecutor =
          new ThreadPoolExecutor(0, MINIMAL_LOADER_THREADS,
            21, TimeUnit.SECONDS,
            new SynchronousQueue<>(),
            daemonThreads(Thread.currentThread().getName() + "-loader-pool"),
            (r, executor) -> {
              throw new Error("more threads are needed then expected");
            });
      }
      return fallBackExecutor;
    }

    @Override
    public void execute(Runnable r) {
      try {
        SHARED_EXECUTOR.execute(r);
      } catch (RejectedExecutionException e) {
        getFallBack().execute(r);
      }
    }

  }

}
