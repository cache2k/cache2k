// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.processor.EntryProcessingException;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.io.IOException;
import java.util.AbstractMap;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.cache2k.api.Cache2kBuilder.of;

/**
 * Check special cases that the cache does in contrast to a
 * ConcurrentHashMap.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class ConcurrentMapExtraTest {

  /**
   * Like {@link java.util.concurrent.ConcurrentHashMap}, null values are rejected.
   */
  @Test
  public void checkForNull() {
    Cache<Integer, String> cache = of(Integer.class, String.class)
      .eternal(true)
      .build();
    ConcurrentMap<Integer, String> map = cache.asMap();
    cache.put(123, "hello");
    assertThatThrownBy(() -> map.containsValue(null))
      .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> map.put(4711, null))
      .isInstanceOf(NullPointerException.class);
    assertThat(map.containsValue("hello")).isTrue();
    cache.close();
  }

  /**
   * Remove with a key or value of another type does not match any entry.
   */
  @Test
  @SuppressWarnings({"unchecked", "rawtypes"})
  public void removeWithOtherType() {
    Cache<Integer, String> cache = of(Integer.class, String.class).build();
    ConcurrentMap map = cache.asMap();
    cache.put(1, "1");
    assertThat(map.remove("1", "1")).isFalse();
    assertThat(map.remove(1, 1)).isFalse();
    assertThat(map.remove(1, "2")).isFalse();
    assertThat(map.remove(1, "1")).isTrue();
    cache.close();
  }

  /**
   * An error thrown by the mapping function is propagated as is, not wrapped.
   */
  @Test
  public void computeError() {
    Cache<Integer, String> cache = of(Integer.class, String.class).build();
    ConcurrentMap<Integer, String> map = cache.asMap();
    assertThatThrownBy(() -> map.computeIfAbsent(1, key -> { throw new MyError(); }))
      .isInstanceOf(MyError.class);
    cache.close();
  }

  /**
   * An entry of the entry set equals another map entry with equal key and value.
   */
  @Test
  public void entrySetContainsAndEquals() {
    Cache<Integer, String> cache = of(Integer.class, String.class).build();
    ConcurrentMap<Integer, String> map = cache.asMap();
    map.put(1, "1");
    assertThat(map.entrySet()).contains(new AbstractMap.SimpleEntry<>(1, "1"));
    assertThat(map.entrySet().contains(new AbstractMap.SimpleEntry<>(1, "2"))).isFalse();
    assertThat(map.entrySet().contains(new AbstractMap.SimpleEntry<>(2, "1"))).isFalse();
    assertThat(map.entrySet().contains("1")).isFalse();
    Map.Entry<Integer, String> entry = map.entrySet().iterator().next();
    assertThat(entry).isEqualTo(new AbstractMap.SimpleEntry<>(1, "1"));
    assertThat(entry).isNotEqualTo(new AbstractMap.SimpleEntry<>(1, "2"));
    assertThat(entry).isNotEqualTo(new AbstractMap.SimpleEntry<>(2, "1"));
    assertThat(entry).isNotEqualTo("1");
    assertThat(entry.hashCode()).isEqualTo(new AbstractMap.SimpleEntry<>(1, "1").hashCode());
    cache.close();
  }

  static class MyError extends Error { }

  /**
   * Sharp expiry wraps the value, the read goes through the slow path.
   */
  @Test
  public void computeIfAbsentExistingSharpExpiry() {
    Cache<Integer, String> cache = of(Integer.class, String.class)
      .sharpExpiry(true)
      .expiryPolicy((key, value, startTime, currentEntry) -> startTime + 300_000)
      .build();
    cache.put(1, "one");
    assertThat(cache.computeIfAbsent(1, k -> "other")).isEqualTo("one");
    cache.close();
  }

  @Test
  public void computeIfAbsentExisting() {
    Cache<Integer, String> cache = of(Integer.class, String.class).build();
    ConcurrentMap<Integer, String> map = cache.asMap();
    map.put(1, "1");
    assertThat(map.computeIfAbsent(1, key -> "2")).isEqualTo("1");
    assertThat(map.computeIfAbsent(2, key -> null)).isNull();
    assertThat(map.containsKey(2)).isFalse();
    cache.close();
  }

  /**
   * A checked exception, thrown sneaky by the mapping function, is propagated wrapped,
   * since it cannot be rethrown as is.
   */
  @Test
  public void computeCheckedException() {
    Cache<Integer, String> cache = of(Integer.class, String.class).build();
    ConcurrentMap<Integer, String> map = cache.asMap();
    assertThatThrownBy(() -> map.compute(1, (key, value) -> sneakyThrow(new IOException())))
      .isInstanceOf(EntryProcessingException.class)
      .hasCauseInstanceOf(IOException.class);
    assertThat(map.containsKey(1)).isFalse();
    cache.close();
  }

  @SuppressWarnings("unchecked")
  private static <T extends Throwable, R> R sneakyThrow(Throwable t) throws T {
    throw (T) t;
  }

}
