// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheClosedException;
import org.cache2k.api.CacheManager;
import org.cache2k.core.WiredCache;
import org.cache2k.api.operation.CacheControl;
import org.cache2k.api.operation.CacheInfo;
import org.cache2k.api.processor.EntryProcessor;
import org.cache2k.testing.category.FastTests;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.junit.rules.TestName;

import java.util.Map;
import java.util.concurrent.ConcurrentMap;

import static java.util.Collections.singleton;
import static java.util.Collections.singletonMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every operation of a closed cache throws {@link CacheClosedException}, as documented at
 * {@link Cache#close()}, except the methods documented to work on a closed cache. The cache holds
 * an entry and has a loader, so no operation is answered without reaching the cache.
 * This class tests the heap cache, subclasses the {@link WiredCache} variants.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class CacheClosedTest {

  static final Integer VALUE = 1;
  static final Integer KEY = 1;
  static final Integer OTHER_KEY = 2;

  /** Tests may run in parallel, a cache name per test */
  @Rule
  public final TestName testName = new TestName();

  Cache<Integer, Integer> cache;
  String nameBeforeClose;
  ConcurrentMap<Integer, Integer> map;

  /**
   * Builder for the tested variant, with a loader.
   */
  protected Cache2kBuilder<Integer, Integer> builder() {
    return Cache2kBuilder.of(Integer.class, Integer.class)
      .loader(key -> key);
  }

  protected boolean expectWiredCache() {
    return false;
  }

  @Before
  public void setUp() {
    cache = builder()
      .name(getClass().getName() + "." + testName.getMethodName())
      .eternal(true)
      .entryCapacity(1000)
      .build();
    cache.put(KEY, VALUE);
    map = cache.asMap();
    nameBeforeClose = cache.getName();
    cache.close();
  }

  private void assertClosed(ThrowingCallable operation) {
    assertThatThrownBy(operation)
      .isInstanceOf(CacheClosedException.class)
      .hasMessageContaining(cache.getName());
  }

  @Test
  public void variant() {
    if (expectWiredCache()) {
      assertThat(cache).isInstanceOf(WiredCache.class);
    } else {
      assertThat(cache).isNotInstanceOf(WiredCache.class);
    }
  }

  @Test
  public void get() {
    assertClosed(() -> cache.get(KEY));
  }

  @Test
  public void getEntry() {
    assertClosed(() -> cache.getEntry(KEY));
  }

  @Test
  public void peek() {
    assertClosed(() -> cache.peek(KEY));
  }

  @Test
  public void peekEntry() {
    assertClosed(() -> cache.peekEntry(KEY));
  }

  @Test
  public void containsKey() {
    assertClosed(() -> cache.containsKey(KEY));
  }

  @Test
  public void put() {
    assertClosed(() -> cache.put(KEY, VALUE));
  }

  @Test
  public void computeIfAbsent() {
    assertClosed(() -> cache.computeIfAbsent(OTHER_KEY, key -> key));
  }

  @Test
  public void putIfAbsent() {
    assertClosed(() -> cache.putIfAbsent(OTHER_KEY, VALUE));
  }

  @Test
  public void peekAndReplace() {
    assertClosed(() -> cache.peekAndReplace(KEY, VALUE));
  }

  @Test
  public void replace() {
    assertClosed(() -> cache.replace(KEY, VALUE));
  }

  @Test
  public void replaceIfEquals() {
    assertClosed(() -> cache.replaceIfEquals(KEY, VALUE, VALUE));
  }

  @Test
  public void peekAndRemove() {
    assertClosed(() -> cache.peekAndRemove(KEY));
  }

  @Test
  public void containsAndRemove() {
    assertClosed(() -> cache.containsAndRemove(KEY));
  }

  @Test
  public void remove() {
    assertClosed(() -> cache.remove(KEY));
  }

  @Test
  public void removeIfEquals() {
    assertClosed(() -> cache.removeIfEquals(KEY, VALUE));
  }

  @Test
  public void removeAllKeys() {
    assertClosed(() -> cache.removeAll(singleton(KEY)));
  }

  @Test
  public void peekAndPut() {
    assertClosed(() -> cache.peekAndPut(KEY, VALUE));
  }

  @Test
  public void expireAt() {
    assertClosed(() -> cache.expireAt(KEY, 0));
  }

  @Test
  public void loadAll() {
    assertClosed(() -> cache.loadAll(singleton(KEY)));
  }

  @Test
  public void reloadAll() {
    assertClosed(() -> cache.reloadAll(singleton(KEY)));
  }

  @Test
  public void invoke() {
    assertClosed(() -> cache.invoke(KEY, entry -> entry.getValue()));
  }

  @Test
  public void mutate() {
    assertClosed(() -> cache.mutate(KEY, entry -> entry.setValue(VALUE)));
  }

  /**
   * Throws, does not return a result per key with the exception.
   */
  @Test
  public void invokeAll() {
    assertClosed(() -> cache.invokeAll(singleton(KEY),
      (EntryProcessor<Integer, Integer, Integer>) entry -> entry.getValue()));
  }

  @Test
  public void mutateAll() {
    assertClosed(() -> cache.mutateAll(singleton(KEY), entry -> entry.setValue(VALUE)));
  }

  @Test
  public void getAll() {
    assertClosed(() -> cache.getAll(singleton(KEY)));
  }

  @Test
  public void peekAll() {
    assertClosed(() -> cache.peekAll(singleton(KEY)));
  }

  @Test
  public void putAll() {
    assertClosed(() -> cache.putAll(singletonMap(KEY, VALUE)));
  }

  /**
   * {@code keys()} and {@code entries()} only create a view, iterating it throws.
   */
  @Test
  public void keys() {
    assertClosed(() -> cache.keys().iterator());
    assertClosed(() -> cache.keys().size());
  }

  @Test
  public void entries() {
    assertClosed(() -> cache.entries().iterator());
    assertClosed(() -> cache.entries().size());
  }

  @Test
  public void removeAll() {
    assertClosed(() -> cache.removeAll());
  }

  @Test
  public void clear() {
    assertClosed(() -> cache.clear());
  }

  @Test
  public void requestInterface() {
    assertClosed(() -> cache.requestInterface(Cache.class));
    assertClosed(() -> cache.requestInterface(Map.class));
    assertClosed(() -> CacheControl.of(cache));
    assertClosed(() -> CacheInfo.of(cache));
  }

  /**
   * {@code asMap()} only creates a view, its operations throw.
   */
  @Test
  public void asMap() {
    assertClosed(() -> cache.asMap().get(KEY));
    assertClosed(() -> map.get(KEY));
    assertClosed(() -> map.put(KEY, VALUE));
    assertClosed(() -> map.containsKey(KEY));
    assertClosed(() -> map.remove(KEY));
    assertClosed(() -> map.size());
    assertClosed(() -> map.isEmpty());
    assertClosed(() -> map.keySet().size());
    assertClosed(() -> map.values().size());
    assertClosed(() -> map.entrySet().size());
    assertClosed(() -> map.entrySet().iterator());
  }

  @Test
  public void closeAgain() {
    assertThatCode(() -> cache.close()).doesNotThrowAnyException();
    assertThat(cache.isClosed()).isTrue();
  }

  @Test
  public void isClosed() {
    assertThat(cache.isClosed()).isTrue();
  }

  @Test
  public void getName() {
    assertThat(cache.getName()).isEqualTo(nameBeforeClose);
  }

  @Test
  public void getCacheManager() {
    assertThat(cache.getCacheManager()).isSameAs(CacheManager.getInstance());
    assertThat(cache.getCacheManager().getCache(cache.getName())).isNull();
  }

  @Test
  public void toStringWithoutStatistics() {
    assertThat(cache.toString())
      .contains(cache.getName())
      .contains("closed=true");
  }

}
