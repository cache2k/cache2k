// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import org.cache2k.Cache2kBuilder;
import org.cache2k.jcache.ExtendedMutableConfiguration;
import org.cache2k.jcache.JCacheConfig;
import org.junit.jupiter.api.Test;

import javax.cache.Cache;
import javax.cache.CacheManager;

import static javax.cache.Caching.getCachingProvider;
import static org.junit.jupiter.api.Assertions.assertEquals;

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

}
