// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.cache.Cache;
import javax.cache.CacheManager;
import javax.cache.configuration.FactoryBuilder;
import javax.cache.configuration.MutableCacheEntryListenerConfiguration;
import javax.cache.configuration.MutableConfiguration;
import javax.cache.event.CacheEntryCreatedListener;
import javax.cache.event.CacheEntryEvent;
import javax.cache.expiry.AccessedExpiryPolicy;
import javax.cache.expiry.Duration;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;

import static javax.cache.Caching.getCachingProvider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Operations of the adapter used for JCache expiry policies that act on access,
 * which the TCK does not reach.
 */
@SuppressWarnings({"NullAway", "nullness"})
public class TouchyJCacheAdapterTest {

  static final AtomicInteger CREATED = new AtomicInteger();

  CacheManager manager;
  Cache<Integer, Integer> cache;

  @BeforeEach
  public void setUp() {
    manager = getCachingProvider().getCacheManager();
    MutableConfiguration<Integer, Integer> cfg = new MutableConfiguration<Integer, Integer>()
      .setTypes(Integer.class, Integer.class)
      // store by value would wrap the adapter in a CopyCacheProxy
      .setStoreByValue(false)
      .setExpiryPolicyFactory(AccessedExpiryPolicy.factoryOf(Duration.ONE_MINUTE));
    cache = manager.createCache(getClass().getName(), cfg);
  }

  @AfterEach
  public void tearDown() {
    cache.close();
    manager.destroyCache(getClass().getName());
    manager.close();
  }

  @Test
  public void isTouchyAdapter() {
    assertThat(cache).isInstanceOf(TouchyJCacheAdapter.class);
    assertThat(cache.toString()).startsWith("TouchyJCacheAdapter!");
  }

  @Test
  public void removeAllKeysAndClear() {
    cache.put(1, 1);
    cache.put(2, 2);
    cache.put(3, 3);
    cache.removeAll(new HashSet<>(Collections.singletonList(1)));
    assertThat(cache.containsKey(1)).isFalse();
    assertThat(cache.containsKey(2)).isTrue();
    cache.clear();
    assertThat(cache.iterator().hasNext()).isFalse();
  }

  @Test
  public void iteratorRemove() {
    cache.put(1, 1);
    Iterator<Cache.Entry<Integer, Integer>> it = cache.iterator();
    assertThat(it.next().getKey()).isEqualTo(1);
    it.remove();
    assertThat(cache.containsKey(1)).isFalse();
  }

  @Test
  public void registerAndDeregisterListener() {
    MutableCacheEntryListenerConfiguration<Integer, Integer> listenerCfg =
      new MutableCacheEntryListenerConfiguration<>(
        FactoryBuilder.factoryOf(CountCreated.class), null, false, true);
    CREATED.set(0);
    cache.registerCacheEntryListener(listenerCfg);
    cache.put(1, 1);
    assertThat(CREATED.get()).isEqualTo(1);
    cache.deregisterCacheEntryListener(listenerCfg);
    cache.put(2, 2);
    assertThat(CREATED.get()).isEqualTo(1);
  }

  @Test
  public void nullArgumentsRejected() {
    assertThatThrownBy(() -> cache.invoke(1, null))
      .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> cache.remove(null, 1))
      .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> cache.remove(1, null))
      .isInstanceOf(NullPointerException.class);
  }

  @Test
  public void entryProcessor_keyUnwrapRemove() {
    cache.put(1, 1);
    Integer key = cache.invoke(1, (entry, args) -> {
      assertThatThrownBy(() -> entry.unwrap(Object.class))
        .isInstanceOf(IllegalArgumentException.class);
      entry.remove();
      return entry.getKey();
    });
    assertThat(key).isEqualTo(1);
    assertThat(cache.containsKey(1)).isFalse();
  }

  public static class CountCreated implements CacheEntryCreatedListener<Integer, Integer> {

    @Override
    public void onCreated(Iterable<CacheEntryEvent<? extends Integer, ? extends Integer>> events) {
      for (CacheEntryEvent<? extends Integer, ? extends Integer> ignored : events) {
        CREATED.incrementAndGet();
      }
    }

  }

}
