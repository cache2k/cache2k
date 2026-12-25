// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.CacheException;
import org.cache2k.CacheEntry;
import org.cache2k.event.CacheEntryCreatedListener;
import org.cache2k.expiry.ExpiryPolicy;
import org.cache2k.io.CacheLoader;
import org.cache2k.io.CacheWriter;
import org.cache2k.io.LoadExceptionInfo;
import org.cache2k.io.ResiliencePolicy;
import org.cache2k.operation.Scheduler;
import org.cache2k.operation.TimeReference;
import org.cache2k.test.util.TestingBase;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
public class CustomizationClosedTest extends TestingBase {

  AtomicInteger unclosed = new AtomicInteger();

  @Test
  public void resiliencePolicy() {
    check(builder().resiliencePolicy(new MyResiliencePolicy()));
  }

  @Test
  public void expiryPolicy() {
    check(builder().expiryPolicy(new MyExpiryPolicy()));
  }

  @Test
  public void expiryAndResiliencePolicy() {
    check(builder()
      .expiryPolicy(new MyExpiryPolicy())
      .resiliencePolicy(new MyResiliencePolicy())
    );
  }

  @Test
  public void scheduler() {
    check(builder()
      .expireAfterWrite(5, TimeUnit.MINUTES)
      .scheduler(new MyScheduler()));
  }

  @Test
  public void timeReference() {
    check(builder()
      .expireAfterWrite(5, TimeUnit.MINUTES)
      .timeReference(new MyTimeReference()));
  }

  @Test
  public void loader() {
    check(builder().loader(new MyLoader()));
  }

  /**
   * An exception from {@code close()} of a customization is propagated by the cache close.
   */
  @Test
  public void closeException() {
    Cache<Integer, Integer> c = builder(Integer.class, Integer.class)
      .loader(new ThrowingCloseLoader())
      .build();
    assertThatCode(c::close)
      .isInstanceOf(CacheException.class)
      .hasMessageContaining("loader.close() exception");
  }

  /**
   * The close is best effort: a customization that fails to close does not leave the
   * customizations open that are closed after it.
   */
  @Test
  public void closeExceptionOthersClosed() {
    Cache<Integer, Integer> c = builder(Integer.class, Integer.class)
      .loader(new ThrowingCloseLoader())
      .resiliencePolicy(new MyResiliencePolicy())
      .timeReference(new MyTimeReference())
      .build();
    assertThatCode(c::close)
      .isInstanceOf(CacheException.class)
      .hasMessageContaining("loader.close() exception");
    assertThat(unclosed.get())
      .as("all closed")
      .isEqualTo(0);
  }

  /**
   * The wired cache closes the writer and listeners also when the loader fails to close.
   * The first exception is thrown, the following are suppressed.
   */
  @Test
  public void closeExceptionWiredOthersClosed() {
    Cache<Integer, Integer> c = builder(Integer.class, Integer.class)
      .loader(new ThrowingCloseLoader())
      .writer(new ThrowingCloseWriter())
      .addListener(new MyCreatedListener())
      .build();
    assertThatCode(c::close)
      .isInstanceOf(CacheException.class)
      .hasMessageContaining("loader.close() exception")
      .satisfies(ex -> assertThat(ex.getSuppressed())
        .singleElement()
        .satisfies(suppressed ->
          assertThat(suppressed).hasMessageContaining("writer.close() exception")));
    assertThat(unclosed.get())
      .as("all closed")
      .isEqualTo(0);
  }

  static class ThrowingCloseWriter implements CacheWriter<Integer, Integer>, AutoCloseable {
    @Override
    public void write(Integer key, Integer value) { }

    @Override
    public void delete(Integer key) { }

    @Override
    public void close() throws Exception {
      throw new Exception("ouch");
    }
  }

  class MyCreatedListener extends Common implements CacheEntryCreatedListener<Integer, Integer> {
    @Override
    public void onEntryCreated(Cache<Integer, Integer> cache, CacheEntry<Integer, Integer> entry) { }
  }

  static class ThrowingCloseLoader implements CacheLoader<Integer, Integer>, AutoCloseable {
    @Override
    public Integer load(Integer key) {
      return key;
    }

    @Override
    public void close() throws Exception {
      throw new Exception("ouch");
    }
  }

  void check(Cache2kBuilder b) {
    b.build().close();
    assertThat(unclosed.get())
      .as("all closed")
      .isEqualTo(0);
  }

  class Common implements AutoCloseable {
    { unclosed.getAndIncrement(); }
    @Override
    public void close() {
      unclosed.decrementAndGet();
    }
  }

  class MyResiliencePolicy extends Common implements ResiliencePolicy {
    @Override
    public long suppressExceptionUntil(Object key, LoadExceptionInfo loadExceptionInfo,
                                       CacheEntry cachedEntry) {
      return 0;
    }
    @Override
    public long retryLoadAfter(Object key, LoadExceptionInfo loadExceptionInfo) {
      return 0;
    }
  }

  class MyLoader extends Common implements CacheLoader {
    @Override
    public Object load(Object key) {
      return key;
    }
  }

  class MyExpiryPolicy extends Common implements ExpiryPolicy {
    @Override
    public long calculateExpiryTime(Object key, Object value, long startTime,
                                    @Nullable CacheEntry currentEntry) {
      return 0;
    }
  }

  class MyTimeReference extends Common implements TimeReference {
    @Override
    public long ticks() {
      return 0;
    }
    @Override
    public void sleep(long ticks) { }
    @Override
    public long ticksToMillisCeiling(long ticks) {
      return 0;
    }
    @Override
    public long toTicks(Duration v) {
      return 0;
    }
    @Override
    public Instant ticksToInstant(long timeInTicks) {
      return null;
    }
  }

  class MyScheduler extends Common implements Scheduler {
    @Override
    public void schedule(Runnable runnable, long delayMillis) { }

    @Override
    public void execute(Runnable command) { }
  }

}
