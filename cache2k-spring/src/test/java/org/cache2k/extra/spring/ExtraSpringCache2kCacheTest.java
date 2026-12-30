// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.spring;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.io.CacheLoaderException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.*;
import static org.cache2k.extra.spring.AbstractCacheTests.createRandomKey;

/**
 * Some extra tests not covered by {@link SpringCache2kCacheTests}
 *
 * @author Jens Wilke
 */
@SuppressWarnings("ConstantConditions")
public class ExtraSpringCache2kCacheTest {

  SpringCache2kCache cache;

  @AfterEach
  public void tearDown() {
    if (cache != null) {
      cache.getNativeCache().close();
    }
  }
  protected SpringCache2kCache getCache() {
    return cache =
      new SpringCache2kCacheManager()
        .defaultSetup(b -> b.entryCapacity(10_000))
        .addCaches(b -> b.name(SpringCache2kCacheTests.class.getSimpleName()))
        .getCache(SpringCache2kCacheTests.class.getSimpleName());
  }

  @Test
  public void testNoLoadingCache() {
    assertThat(getCache().isLoaderPresent()).isFalse();
  }

  /**
   * Missing from the generic tests
   */
  @Test
  public void testEvict() {
    SpringCache2kCache cache = getCache();
    String key = createRandomKey();
    Object value = "george";
    cache.put(key, value);
    assertThat(cache.get(key).get()).isEqualTo(value);
    cache.evict(key);
    assertThat(cache.get(key)).isNull();
  }

  /**
   * Missing from the generic tests
   */
  @Test
  public void testTypeCheck() {
    SpringCache2kCache cache = getCache();
    String key = AbstractCacheTests.createRandomKey();
    Object value = "george";
    cache.put(key, value);
    assertThatCode(() -> cache.get(key, Integer.class))
      .isInstanceOf(IllegalStateException.class);
  }

  @Test
  public void testLoadingCache() {
    String cacheName = ExtraSpringCache2kCacheTest.class.getSimpleName() + "-withLoader";
    SpringCache2kCache cacheWithLoader = constructCache(cacheName, b ->
        b.loader(key -> "123")
      );
    assertThat(cacheWithLoader.isLoaderPresent()).isTrue();
    cacheWithLoader.getNativeCache().close();
  }

  SpringCache2kCache constructCache(String cacheName,
      Function<Cache2kBuilder<Object, Object>, Cache2kBuilder<Object, Object>> fun) {
    return new SpringCache2kCacheManager()
      .addCaches(b ->
        fun.apply(b.keyType(Object.class).valueType(Object.class).name(cacheName)))
      .getCache(cacheName);
  }

  @Test
  public void testLoadingCacheWithException() {
    String cacheName =
      ExtraSpringCache2kCacheTest.class.getSimpleName() + "-withLoaderException";
    SpringCache2kCache cacheWithLoader = constructCache(cacheName, b -> b
      .loader(key -> { throw new IOException("ouch"); })
    );
    assertThatCode(() ->
      cacheWithLoader.get("123", (Callable<Object>) null))
      .isInstanceOf(CacheLoaderException.class);
  }

  @Test
  public void testLoadingCacheAdvancedLoader() {
    String cacheName =
      ExtraSpringCache2kCacheTest.class.getSimpleName() + "-withAdvancedLoader";
    SpringCache2kCache cacheWithLoader = constructCache(cacheName, b -> b
      .loader((key, startTime, currentEntry) -> "123"));
    assertThat(cacheWithLoader.isLoaderPresent()).isTrue();
    Object v = cacheWithLoader.get("321", () -> {
      fail("this is never called");
      return null;
    });
    assertThat(v).isEqualTo("123");
    cacheWithLoader.getNativeCache().close();
  }

}
