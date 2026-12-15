// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite;

import org.cache2k.CacheEntry;
import org.cache2k.expiry.RefreshAheadPolicy;
import org.cache2k.io.CacheLoaderException;
import org.cache2k.io.LoadExceptionInfo;
import org.cache2k.io.ResiliencePolicy;
import org.cache2k.operation.TimeReference;
import org.cache2k.pinpoint.ExpectedException;
import org.cache2k.processor.EntryProcessingException;
import org.cache2k.processor.MutableCacheEntry;
import org.cache2k.testsuite.support.AbstractCacheTester;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Check behavior of default exception propagator.
 *
 * @author Jens Wilke
 */
public class DefaultExceptionPropagationTest<K, V> extends AbstractCacheTester<K, V> {

  static final String FUTURE_TIME_STRING = "2047-05-25T09:30:12.123";
  static final long FUTURE_TIME_MILLIS = LocalDateTime.parse(FUTURE_TIME_STRING)
    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

  @Test
  public void setAndCheck() {
    init(b -> b.setup(this::resilienceCacheExceptions));
    invoke(k0, entry -> entry.setException(new ExpectedException()));
    checkAccessVariants();
  }

  @Test
  public void loaderExceptionAndCheck() {
    init(b -> b
      .loader(key -> { throw new ExpectedException(); } )
      .setup(this::resilienceCacheExceptions));
    loadAll(Collections.singletonList(k0));
    checkAccessVariants();
    assertThatCode(() -> get(k0))
      .isInstanceOf(CacheLoaderException.class)
      .hasMessageContaining("expiry=ETERNAL");
  }

  @Test
  public void loaderAndRefreshExceptionAndCheck() {
    init(b -> b
      .expireAfterWrite(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
      .refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT)
      .loader(key -> { throw new ExpectedException(); } )
      .setup(this::resilienceCacheExceptions));
    loadAll(Collections.singletonList(k0));
    checkAccessVariants();
    assertThatCode(() -> get(k0))
      .isInstanceOf(CacheLoaderException.class)
      .hasMessageContaining("expiry=");
  }

  @Test
  public void loaderExceptionUntilFutureTime() {
    init(b -> b
      .refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT)
      .loader(key -> { throw new ExpectedException(); } )
      .resiliencePolicy(new ResiliencePolicy<K, V>() {
        @Override
        public long suppressExceptionUntil(K key, LoadExceptionInfo<K, V> loadExceptionInfo, CacheEntry<K, V> cachedEntry) {
          return 0;
        }
        @Override
        public long retryLoadAfter(K key, LoadExceptionInfo<K, V> loadExceptionInfo) {
          return FUTURE_TIME_MILLIS;
        }
      }));
    loadAll(Collections.singletonList(k0));
    checkAccessVariants();
    assertThatCode(() -> get(k0))
      .isInstanceOf(CacheLoaderException.class)
      .hasMessageContaining("expiry=" + FUTURE_TIME_STRING);
  }

  /**
   * The expiry time in the message is converted with the time reference of the cache,
   * here one that counts in seconds.
   */
  @Test
  public void loaderExceptionUntilFutureTime_secondsTimeReference() {
    init(b -> b
      .timeReference(new SecondsTimeReference())
      .refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT)
      .loader(key -> { throw new ExpectedException(); } )
      .resiliencePolicy(new ResiliencePolicy<K, V>() {
        @Override
        public long suppressExceptionUntil(K key, LoadExceptionInfo<K, V> loadExceptionInfo, CacheEntry<K, V> cachedEntry) {
          return 0;
        }
        @Override
        public long retryLoadAfter(K key, LoadExceptionInfo<K, V> loadExceptionInfo) {
          return FUTURE_TIME_MILLIS / 1000;
        }
      }));
    assertThatCode(() -> get(k0))
      .isInstanceOf(CacheLoaderException.class)
      .hasMessageContaining("expiry=" + FUTURE_TIME_STRING.substring(0, 19) + ",");
  }

  static class SecondsTimeReference implements TimeReference {

    @Override
    public long ticks() { return System.currentTimeMillis() / 1000; }

    @Override
    public void sleep(long ticks) throws InterruptedException { Thread.sleep(ticks * 1000); }

    @Override
    public long ticksToMillisCeiling(long ticks) { return ticks * 1000; }

    @Override
    public long toTicks(Duration v) { return v.getSeconds(); }

    @Override
    public Instant ticksToInstant(long timeInTicks) { return Instant.ofEpochSecond(timeInTicks); }

  }

  @Test
  public void loaderExceptionImmediateExpiry() {
    init(b -> b
      .loader(key -> { throw new ExpectedException(); } ));
    assertThatCode(() -> get(k0))
      .isInstanceOf(CacheLoaderException.class)
      .hasMessageNotContainingAny("expiry=");
  }

  /**
   * Check every access variant correctly throws the exception
   */
  @SuppressWarnings("ConstantConditions")
  private void checkAccessVariants() {
    assertThatCode(() -> getEntry(k0).getValue())
      .isInstanceOf(CacheLoaderException.class);
    assertThatCode(() -> peekEntry(k0).getValue())
      .isInstanceOf(CacheLoaderException.class);
    assertThatCode(() -> get(k0))
      .isInstanceOf(CacheLoaderException.class);
    assertThatCode(() -> invoke(k0, MutableCacheEntry::getValue))
      .isInstanceOf(EntryProcessingException.class)
      .getCause().isInstanceOf(CacheLoaderException.class);
    assertThatCode(() -> peek(k0))
      .isInstanceOf(CacheLoaderException.class);
    assertThatCode(() -> entries().iterator().next().getValue())
      .isInstanceOf(CacheLoaderException.class);
    assertThatCode(() -> peekAndRemove(k0))
      .isInstanceOf(CacheLoaderException.class);
  }

}
