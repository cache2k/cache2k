// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.expiry;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.event.CacheEntryExpiredListener;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.pinpoint.ExpectedException;
import org.cache2k.testsuite.support.DataType;
import org.cache2k.testsuite.support.AbstractCacheTester;
import org.cache2k.testsuite.support.TestContext;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @see org.cache2k.testsuite.api.ExpiryApiTest
 * @author Jens Wilke
 */
public class ExpirySetupTest<K, V> extends AbstractCacheTester<K, V> {

  @Test
  public void defaults() {
    init(b -> {
      Cache2kConfig<K, V> cfg = b.config();
      assertFalse(cfg.isEternal());
      assertNull(cfg.getExpireAfterWrite());
    });
  }

  @Test
  public void maxExpireAfterWrite() {
    init(b -> b.expireAfterWrite(TIME_MAX_MILLIS, TimeUnit.MILLISECONDS));
    put(k0, v0);
  }

  @Test
  public void setExpiryTime_maxMinusOne() {
    init();
    mutate(k0, entry -> {
      entry.setExpiryTime(Long.MAX_VALUE - 1);
      entry.setValue(v0);
    });
  }

  @Test
  public void setExpiryTime_max() {
    init();
    mutate(k0, entry -> {
      entry.setExpiryTime(Long.MAX_VALUE);
      entry.setValue(v0);
    });
  }

  /**
   * If eternal is set to true, no real expiry that needs the timer is
   * expected. Setting expiry works for NOW and ETERNAL
   */
  @Test
  public void eternal_true_setExpiryTime() {
    init(b -> b.eternal(true));
    // no effect, entry does not exist
    invoke(k0, entry -> entry.setExpiryTime(123));
    put(k0, v0);
    // ETERNAL is okay, does not need timer
    invoke(k0, entry -> entry.setExpiryTime(ExpiryTimeValues.ETERNAL));
    // NOW is okay, does not need timer
    invoke(k0, entry -> entry.setExpiryTime(ExpiryTimeValues.NOW));
    assertFalse(containsKey(k0));
    put(k0, v0);
    // exception with real time
    assertThatCode(() -> {
      expireAt(k0, 123);
    }).isInstanceOf(IllegalArgumentException.class);
    assertThatCode(() -> {
      invoke(k0, entry -> entry.setExpiryTime(123));
    }).isInstanceOf(IllegalArgumentException.class);
    // check that entry can be updated and no lock is held
    put(k0, v0);
  }

  @Test
  public void eternal_false_setExpiryTime() {
    init(b -> b.eternal(false));
    put(k0, v0);
    invoke(k0, entry -> entry.setExpiryTime(123));
    assertFalse(containsKey(k0));
    invoke(k0, entry -> entry.setValue(v0).setExpiryTime(TIME_MAX_MILLIS));
    assertThat((long) invoke(k0, entry -> entry.getExpiryTime())).isEqualTo(TIME_MAX_MILLIS);
    long delta = 123;
    within(delta)
      .expectMaybe(() -> {
        long t1 = now() + delta;
        invoke(k0, entry -> entry.setValue(v0).setExpiryTime(-t1));
        assertThat((long) invoke(k0, entry -> entry.getExpiryTime())).isEqualTo(t1);
        invoke(k0, entry -> entry.setValue(v0).setExpiryTime(t1));
        assertThat((long) invoke(k0, entry -> entry.getExpiryTime())).isEqualTo(t1);
      });
    invoke(k0, entry -> entry.setValue(v0).setExpiryTime(TIME_MAX_MILLIS));
    assertThat((long) invoke(k0, entry -> entry.getExpiryTime())).isEqualTo(TIME_MAX_MILLIS);
    invoke(k0, entry -> entry.setValue(v0).setExpiryTime(-TIME_MAX_MILLIS));
    assertThat((long) invoke(k0, entry -> entry.getExpiryTime())).isEqualTo(TIME_MAX_MILLIS);
  }

  @Test
  public void expiryAfterWrite_setExpiryTime() {
    Duration expireAfterWrite = Duration.ofDays(12);
    init(b -> b.expireAfterWrite(expireAfterWrite));
    long capTicks = clock().toTicks(expireAfterWrite);
    long t0 = now();
    invoke(k0, entry -> entry.setValue(v0).setExpiryTime(TIME_MAX_MILLIS));
    assertThat((long) invoke(k0, entry -> entry.getExpiryTime()))
      .isLessThanOrEqualTo(now() + capTicks)
      .isGreaterThanOrEqualTo(t0 + capTicks);
    t0 = now();
    invoke(k0, entry -> entry.setValue(v0).setExpiryTime(-TIME_MAX_MILLIS));
    assertThat((long) invoke(k0, entry -> entry.getExpiryTime()))
      .isLessThanOrEqualTo(now() + capTicks)
      .isGreaterThanOrEqualTo(t0 + capTicks);
  }

  @Test
  public void expiryAfterWrite_expireAt() {
    Duration expireAfterWrite = Duration.ofDays(12);
    init(b -> b.expireAfterWrite(expireAfterWrite));
    long capTicks = clock().toTicks(expireAfterWrite);
    long t0 = now();
    put(k0, v0);
    expireAt(k0, TIME_MAX_MILLIS);
    assertThat((long) invoke(k0, entry -> entry.getExpiryTime()))
      .isLessThanOrEqualTo(now() + capTicks)
      .isGreaterThanOrEqualTo(t0 + capTicks);
    t0 = now();
    expireAt(k0, -TIME_MAX_MILLIS);
    assertThat((long) invoke(k0, entry -> entry.getExpiryTime()))
      .isLessThanOrEqualTo(now() + capTicks)
      .isGreaterThanOrEqualTo(t0 + capTicks);
  }

  @Test
  public void setExpiry_setException() {
    init(b -> b.setup(this::resilienceCacheExceptions));
    invoke(k0, entry -> entry.setException(new ExpectedException()));
    invoke(k0, entry -> entry.setExpiryTime(now() + BIG_DURATION_TICKS));
    assertThatCode(() -> {
      get(k0);
    }).hasMessageContaining("expiry=");
    invoke(k0, entry -> entry.setException(new ExpectedException()).setExpiryTime(now() + BIG_DURATION_TICKS));
    assertThatCode(() -> {
      get(k0);
    }).hasMessageContaining("expiry=");
  }

  @Test
  public void zeroExpiry() {
    init(b -> b.expireAfterWrite(Duration.ZERO));
    assertThat(control().getExpiryAfterWriteTicks()).isEqualTo(0);
  }

  @Test
  public void eternalExpiry() {
    init();
    assertThat(control().getExpiryAfterWriteTicks()).isEqualTo(Long.MAX_VALUE);
  }

  @Test
  public void expiry42sec() {
    init(b -> b.expireAfterWrite(Duration.ofSeconds(42)));
    assertThat(control().getExpiryAfterWriteTicks()).isEqualTo(TimeUnit.SECONDS.toMillis(42));
  }

  /**
   * An expiry policy alone does not set an expire after write time.
   */
  @Test
  public void expiryPolicyOnly() {
    init(b -> b.expiryPolicy((key, value, startTime, currentEntry) -> startTime + 4711));
    assertThat(control().getExpiryAfterWriteTicks()).isEqualTo(Long.MAX_VALUE);
  }

  public static class ExpirySetupTestWithObjectsTest extends ExpirySetupTest<Object, Object> {

    @Override
    protected TestContext<Object, Object> provideTestContext() {
      return new TestContext<>(DataType.OBJ_KEYS, DataType.OBJ_VALUES);
    }
  }

  public static class ExpirySetupTestWithWiredCacheTest extends ExpirySetupTest<Object, Object> {

    @Override
    protected Cache2kBuilder<Object, Object> provideBuilder() {
      return super.provideBuilder().addListener(
        (CacheEntryExpiredListener<Object, Object>) (cache, entry) -> { });
    }

  }

}
