// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.event.CacheEntryCreatedListener;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.testing.category.FastTests;
import org.cache2k.test.util.CacheRule;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Additional loader tests with listeners. Generally add always a dummy listener
 * to switch to the wiredcache implementation.
 *
 * @author Jens Wilke
 * @see org.cache2k.core.WiredCache
 */
@Category(FastTests.class)
public class CacheLoaderWiredCacheTest extends CacheLoaderTest {

  {
    target.enforceWiredCache();
  }

  @Test
  public void testLoaderWithListener() {
    AtomicInteger _countCreated =  new AtomicInteger();
    Cache<Integer, Integer> c = target.cache(b -> b.loader(key -> key * 2)
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (c1, e) -> _countCreated.incrementAndGet()));
    assertThat(_countCreated.get()).isEqualTo(0);
    assertThat(c.get(5)).isEqualTo((Integer) 10);
    assertThat(_countCreated.get()).isEqualTo(1);
    assertThat(c.get(10)).isEqualTo((Integer) 20);
    assertThat(c.containsKey(2)).isFalse();
    assertThat(c.containsKey(5)).isTrue();
    c.close();
  }

  /**
   * @see CacheLoaderTest#advancedLoaderEntryNotSetIfExpired()
   */
  @Test
  public void asyncLoaderEntryNotSetIfExpired() {
    Cache<Integer, Integer> c = target.cache(new CacheRule.Context<Integer, Integer>() {
      @Override
      public void extend(Cache2kBuilder<Integer, Integer> b) {
        b.loader((key, context, callback) -> {
          assertThat(context.getCurrentEntry()).isNull();
          callback.onLoadSuccess(key);
        });
      }
    });
    c.get(123);
    c.expireAt(123, ExpiryTimeValues.NOW);
    c.get(123);
  }

  /**
   * @see CacheLoaderTest#advancedLoaderEntrySetIfExpiredWithKeepData()
   */
  @Test
  public void asyncLoaderEntrySetIfExpiredWithKeepData() {
    AtomicBoolean expectEntry = new AtomicBoolean();
    Cache<Integer, Integer> c = target.cache(new CacheRule.Context<Integer, Integer>() {
      @Override
      public void extend(Cache2kBuilder<Integer, Integer> b) {
        b.keepDataAfterExpired(true);
        b.loader((key, context, callback) -> {
          if (expectEntry.get()) {
            assertThat(context.getCurrentEntry()).isNotNull();
          } else {
            assertThat(context.getCurrentEntry()).isNull();
          }
          callback.onLoadSuccess(key);
        });
      }
    });
    c.get(123);
    c.expireAt(123, ExpiryTimeValues.NOW);
    expectEntry.set(true);
    c.get(123);
  }

}
