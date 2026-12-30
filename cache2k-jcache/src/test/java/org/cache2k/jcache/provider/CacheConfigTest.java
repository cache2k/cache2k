// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.jcache.ExtendedMutableConfiguration;
import org.cache2k.jcache.JCacheConfig;
import org.junit.jupiter.api.Test;

import javax.cache.Cache;
import javax.cache.CacheManager;
import javax.cache.configuration.Configuration;

import static javax.cache.Caching.getCachingProvider;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * @author Jens Wilke
 */
public class CacheConfigTest {

  final String CACHE_NAME = getClass().getSimpleName();
  Cache<Object, Object> cache;

  @Test
  public void test() {
    CacheManager mgr = getCachingProvider().getCacheManager();
    cache = mgr.createCache(CACHE_NAME, ExtendedMutableConfiguration.of(
      Cache2kBuilder.forUnknownTypes()
        .with(JCacheConfig.class, b -> b
          .supportOnlineListenerAttachment(true)
          .enableStatistics(true)
          .enableManagement(true)
          .enableReadThrough(true)
        )
        .loader(k -> k)));
    Object v = cache.get(1);
    assertEquals(1, v);
    cache.close();
  }

  /**
   * The name in the cache2k configuration must match the name of the JCache.
   */
  @Test
  public void cacheNameMismatch() {
    CacheManager mgr = getCachingProvider().getCacheManager();
    assertThrows(IllegalArgumentException.class, () ->
      mgr.createCache(CACHE_NAME + "-mismatch", ExtendedMutableConfiguration.of(
        Cache2kBuilder.forUnknownTypes().name("otherName"))));
  }

  /**
   * A configuration that is not a {@link javax.cache.configuration.CompleteConfiguration}:
   * types and store by value are used.
   */
  @Test
  public void onlyBasicConfiguration() {
    CacheManager mgr = getCachingProvider().getCacheManager();
    Configuration<String, Integer> cfg = new Configuration<String, Integer>() {
      @Override
      public Class<String> getKeyType() { return String.class; }
      @Override
      public Class<Integer> getValueType() { return Integer.class; }
      @Override
      public boolean isStoreByValue() { return false; }
    };
    Cache<String, Integer> c = mgr.createCache(CACHE_NAME + "-basic", cfg);
    c.put("a", 1);
    assertEquals(1, c.get("a"));
    assertEquals(String.class, c.getConfiguration(Configuration.class).getKeyType());
    assertFalse(c.getConfiguration(Configuration.class).isStoreByValue());
    c.close();
  }

}
