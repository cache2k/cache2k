// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.ForwardingCache;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CacheWrapper;
import org.cache2k.api.event.CacheEntryCreatedListener;
import org.cache2k.api.event.CacheEntryEvictedListener;
import org.cache2k.api.event.CacheEntryExpiredListener;
import org.cache2k.api.event.CacheEntryRemovedListener;
import org.cache2k.api.event.CacheEntryUpdatedListener;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.Cache2kBuilder.of;
import static org.cache2k.api.expiry.ExpiryTimeValues.NOW;
import static org.junit.Assert.assertSame;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class CacheWrapperTest {

  @Test
  public void tracing() {
    Cache<Integer, Integer> cache =
      of(Integer.class, Integer.class)
        .setup(b -> b.config().setTraceCacheWrapper(new CacheWrapper() {
          @Override
          public <K, V> Cache<K, V> wrap(CacheBuildContext<K, V> context, Cache<K, V> cache) {
            return new ForwardingCache<K, V>() {
              @Override
              protected Cache<K, V> delegate() {
                return cache;
              }

              @Override
              public String toString() {
                return "tracing";
              }
            };
          }
        })).build();
    cache.put(1, 1);
    assertThat(cache.toString()).isEqualTo("tracing");
    assertThat(cache.getCacheManager().getCache(cache.getName())).isSameAs(cache);
    cache.close();
  }

  @Test
  public void general() {
    Cache<Integer, Integer> cache =
      of(Integer.class, Integer.class)
        .setup(b -> b.config().setCacheWrapper(new CacheWrapper() {
          @Override
          public <K, V> Cache<K, V> wrap(CacheBuildContext<K, V> context, Cache<K, V> cache) {
            return new ForwardingCache<K, V>() {
              @Override
              protected Cache<K, V> delegate() {
                return cache;
              }

              @Override
              public String toString() {
                return "general";
              }
            };
          }
        })).build();
    cache.put(1, 1);
    assertThat(cache.toString()).isEqualTo("general");
    assertThat(cache.getCacheManager().getCache(cache.getName())).isSameAs(cache);
    cache.close();
  }

  /**
   * Is wrapped cache reference send to listeners?
   */
  @Test
  public void eventsGetWrappedReference() {
    AtomicReference<Cache> createdEventCache = new AtomicReference<>();
    AtomicReference<Cache> updatedEventCache = new AtomicReference<>();
    AtomicReference<Cache> removedEventCache = new AtomicReference<>();
    AtomicReference<Cache> evictedEventCache = new AtomicReference<>();
    AtomicReference<Cache> expiredEventCache = new AtomicReference<>();
    Cache<Integer, Integer> cache =
      of(Integer.class, Integer.class)
        .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache2, entry)
          -> createdEventCache.set(cache2))
        .addListener((CacheEntryUpdatedListener<Integer, Integer>) (cache2, currentEntry, newEntry)
          -> updatedEventCache.set(cache2))
        .addListener((CacheEntryRemovedListener<Integer, Integer>) (cache2, entry)
          -> removedEventCache.set(cache2))
        .addListener((CacheEntryEvictedListener<Integer, Integer>) (cache2, entry)
          -> evictedEventCache.set(cache2))
        .addListener((CacheEntryEvictedListener<Integer, Integer>) (cache2, entry)
          -> evictedEventCache.set(cache2))
        .addListener((CacheEntryExpiredListener<Integer, Integer>) (cache2, entry)
          -> expiredEventCache.set(cache2))
        .entryCapacity(10)
        .setup(b -> b.config().setCacheWrapper(new CacheWrapper() {
          @Override
          public <K, V> Cache<K, V> wrap(CacheBuildContext<K, V> context, Cache<K, V> cache) {
            return new ForwardingCache<K, V>() {
              @Override
              protected Cache<K, V> delegate() {
                return cache;
              }

              @Override
              public String toString() {
                return "general";
              }
            };
          }
        })).build();
    cache.put(1, 1);
    cache.put(1, 2);
    cache.remove(1);
    for (int i = 0; i < 100; i++) {
      cache.put(i, i);
    }
    cache.put(1, 1);
    cache.invoke(1, entry -> entry.setExpiryTime(NOW));
    assertThat(cache.toString()).isEqualTo("general");
    assertThat(cache.getCacheManager().getCache(cache.getName())).isSameAs(cache);
    assertSame("created event got wrapped cache", cache, createdEventCache.get());
    assertSame("updated event got wrapped cache", cache, updatedEventCache.get());
    assertSame("removed event got wrapped cache", cache, removedEventCache.get());
    assertSame("evicted event got wrapped cache", cache, evictedEventCache.get());
    assertSame("expired event got wrapped cache", cache, expiredEventCache.get());
    cache.close();
  }

}
