// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.Cache;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.core.eviction.AbstractEviction.MINIMUM_CAPACITY_FOR_CHUNKING;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class ChangeCapacityOrResizeTest extends TestingBase {

  @Test
  public void checkResize() {
    Cache<Integer, Integer> cache = builder().entryCapacity(10).build();
    cache.put(1, 2);
    cache.put(2, 2);
    cache.put(3, 2);
    ((InternalCache) cache).getEviction().changeCapacity(1);
    cache.put(1, 1);
    cache.put(2, 1);
    assertThat(cache.containsKey(1))
      .as("caching at capacity 1, previous insert is evicted")
      .isFalse();
    ((InternalCache) cache).getEviction().changeCapacity(10);
    cache.put(1, 2);
    cache.put(2, 2);
    cache.put(3, 2);
    assertThat(cache.asMap().size() >= 3)
      .as("caching all again")
      .isTrue();
  }

  @Test
  public void checkResizeBigCache() {
    final long size = 12003;
    assertThat(size > MINIMUM_CAPACITY_FOR_CHUNKING).isTrue();
    Cache<Integer, Integer> cache = buildAndPopulate(size);
    ((InternalCache) cache).getEviction().changeCapacity(1);
    assertThat(cache.asMap().size() < 1000)
      .as("Size is low, but typically not 1")
      .isTrue();
  }

  private Cache<Integer, Integer> buildAndPopulate(long size) {
    Cache<Integer, Integer> cache = builder().entryCapacity(size).build();
    for (int i = 0; i < size; i++) {
      cache.put(i, i);
    }
    return cache;
  }

  @Test
  public void checkResizeSmallCache() {
    final long size = MINIMUM_CAPACITY_FOR_CHUNKING - 1;
    Cache<Integer, Integer> cache = buildAndPopulate(size);
    ((InternalCache) cache).getEviction().changeCapacity(1);
    assertThat(cache.asMap().size()).isEqualTo(1);
  }

  @Test(expected = IllegalArgumentException.class)
  public void resizeTo0() {
    final long size = 1;
    Cache<Integer, Integer> cache = buildAndPopulate(size);
    ((InternalCache) cache).getEviction().changeCapacity(0);
  }

  @Test(expected = IllegalArgumentException.class)
  public void resizeNegative() {
    final long size = 1;
    Cache<Integer, Integer> cache = buildAndPopulate(size);
    ((InternalCache) cache).getEviction().changeCapacity(-4711);
  }

}
