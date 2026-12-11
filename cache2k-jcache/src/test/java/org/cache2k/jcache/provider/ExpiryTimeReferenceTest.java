// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import org.cache2k.Cache2kBuilder;
import org.cache2k.jcache.ExtendedMutableConfiguration;
import org.cache2k.operation.TimeReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.cache.Cache;
import javax.cache.CacheManager;
import javax.cache.configuration.Factory;
import javax.cache.expiry.AccessedExpiryPolicy;
import javax.cache.expiry.CreatedExpiryPolicy;
import javax.cache.expiry.Duration;
import javax.cache.expiry.ExpiryPolicy;
import javax.cache.expiry.ModifiedExpiryPolicy;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import static javax.cache.Caching.getCachingProvider;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The JCache expiry durations are converted to the ticks of the time reference of the
 * cache, which may differ from milliseconds.
 *
 * @author Jens Wilke
 */
public class ExpiryTimeReferenceTest {

  static final long MICROS_PER_MILLI = 1000;
  static final Duration ONE_MINUTE = new Duration(TimeUnit.MINUTES, 1);
  static final long ONE_MINUTE_TICKS = TimeUnit.MINUTES.toMillis(1) * MICROS_PER_MILLI;

  final MicrosTimeReference clock = new MicrosTimeReference();
  CacheManager manager;
  Cache<Integer, Integer> cache;

  @AfterEach
  public void tearDown() {
    if (cache != null) {
      cache.close();
    }
    if (manager != null) {
      manager.close();
    }
  }

  @Test
  public void modifiedExpiryPolicy() {
    checkExpiryTicks(ModifiedExpiryPolicy.factoryOf(ONE_MINUTE));
  }

  @Test
  public void createdExpiryPolicy() {
    checkExpiryTicks(CreatedExpiryPolicy.factoryOf(ONE_MINUTE));
  }

  /**
   * Uses the generic adapter for the JCache expiry policy.
   */
  @Test
  public void accessedExpiryPolicy() {
    checkExpiryTicks(AccessedExpiryPolicy.factoryOf(ONE_MINUTE));
  }

  void checkExpiryTicks(Factory<? extends ExpiryPolicy> expiryPolicyFactory) {
    manager = getCachingProvider().getCacheManager();
    ExtendedMutableConfiguration<Integer, Integer> cfg = ExtendedMutableConfiguration.of(
      Cache2kBuilder.of(Integer.class, Integer.class)
        .timeReference(clock));
    cfg.setExpiryPolicyFactory(expiryPolicyFactory);
    cache = manager.createCache(getClass().getName(), cfg);
    long before = clock.ticks();
    cache.put(1, 1);
    long after = clock.ticks();
    @SuppressWarnings("unchecked")
    org.cache2k.Cache<Integer, Integer> c2kCache = cache.unwrap(org.cache2k.Cache.class);
    long expiryTime = c2kCache.invoke(1, entry -> entry.getExpiryTime());
    assertThat(expiryTime)
      .as("one minute in microseconds after the put")
      .isBetween(before + ONE_MINUTE_TICKS, after + ONE_MINUTE_TICKS);
  }

  /**
   * Time reference with microseconds as ticks.
   */
  static class MicrosTimeReference implements TimeReference {

    @Override
    public long ticks() {
      return System.currentTimeMillis() * MICROS_PER_MILLI;
    }

    @Override
    public void sleep(long ticks) throws InterruptedException {
      Thread.sleep(ticks / MICROS_PER_MILLI);
    }

    @Override
    public long ticksToMillisCeiling(long ticks) {
      return (ticks + MICROS_PER_MILLI - 1) / MICROS_PER_MILLI;
    }

    @Override
    public long toTicks(java.time.Duration v) {
      return v.toMillis() * MICROS_PER_MILLI;
    }

    @Override
    public Instant ticksToInstant(long ticks) {
      return Instant.ofEpochMilli(ticks / MICROS_PER_MILLI);
    }

  }

}
