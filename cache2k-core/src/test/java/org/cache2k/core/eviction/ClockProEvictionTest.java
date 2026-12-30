// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.Cache;
import org.cache2k.core.internal.InternalConfig;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static java.lang.Math.max;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.core.eviction.ClockProPlusEviction.HIT_COUNTER_DECREASE_SHIFT;

/**
 * Run simple access patterns that provide test coverage on the clock pro
 * eviction.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class ClockProEvictionTest extends TestingBase {

  protected Cache<Integer, Integer> provideCache(long size) {
    return builder(Integer.class, Integer.class)
      .eternal(true)
      .entryCapacity(size)
      .build();
  }

  @Test
  public void testChunking() {
    final int maxSize = 10000;
    final int minChunkSize = 1;
    Cache<Integer, Integer> c = builder(Integer.class, Integer.class)
      .with(InternalConfig.class, b -> b.evictionSegmentCount(2))
      .eternal(true)
      .entryCapacity(maxSize)
      .build();
    int evictionChunk = 1;
    int previousSize = 0;
    for (int i = 0; i < maxSize * 2; i++) {
      c.put(i, 1);
      int size = c.asMap().size();
      if (size < previousSize + 1) {
        evictionChunk = max((previousSize + 1) - size, evictionChunk);
      }
      if (evictionChunk > minChunkSize) {
        break;
      }
      previousSize = size;
    }
    assertThat(evictionChunk)
      .as("chunked eviction happened")
      .isGreaterThan(minChunkSize);
  }

  @Test
  public void test1() {
    final int size = 1;
    Cache<Integer, Integer> c = provideCache(size);
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    int count = 0;
    for (int k : c.keys()) {
      count++;
    }
    assertThat(count).isEqualTo(size);
  }

  @Test
  public void test30() {
    final int size = 30;
    Cache<Integer, Integer> c = provideCache(size);
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    int count = 0;
    for (int k : c.keys()) {
      count++;
    }
    assertThat(count).isEqualTo(size);
  }

  @Test
  public void testEvictCold() {
    final int size = 30;
    Cache<Integer, Integer> c = provideCache(size);
    for (int i = 0; i < size / 2; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size / 2; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    int count = 0;
    for (int k : c.keys()) {
      count++;
    }
    assertThat(count).isEqualTo(size);
  }

  @Test
  public void testEvictHot() {
    final int size = 30;
    Cache<Integer, Integer> c = provideCache(size);
    for (int i = 0; i < size / 2; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size / 2; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    for (int i = size / 2; i < size; i++) {
      c.put(i, i);
    }
    for (int i = size / 2; i < size; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    int count = 0;
    for (int k : c.keys()) {
      count++;
    }
    assertThat(count).isEqualTo(size);
  }

  /**
   * Additional test to extend test coverage
   */
  @Test
  public void testEvictHot2() {
    final int size = 30;
    Cache<Integer, Integer> c = provideCache(size);
    for (int i = 0; i < size / 2; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size / 2; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    assertThat(countEntriesViaIteration()).isEqualTo(size);
    for (int i = size / 2; i < size; i++) {
      c.put(i, i);
    }
    for (int i = size / 2; i < size; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < size / 3; i++) {
      c.put(i, i);
    }
    int hitCounterDecreaseShift = HIT_COUNTER_DECREASE_SHIFT;
    for (int j = 0; j < 1 << hitCounterDecreaseShift + 1; j++) {
      for (int i = 0; i < size / 4; i++) {
        c.put(i, i);
      }
    }
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    assertThat(countEntriesViaIteration()).isEqualTo(size);
  }

  /**
   * Two evicted keys with the same hash code share one ghost entry: the ghost is only
   * moved to the front of the ghost list for the second key. Both keys must be on the cold
   * clock at the same time, if the first is evicted before the second is inserted, the
   * second is a ghost hit and goes to the hot clock.
   */
  @Test
  public void evictKeysWithSameHashCode() {
    final int size = 100;
    Cache<Object, Integer> c = builder(Object.class, Integer.class)
      .eternal(true)
      .entryCapacity(size)
      .build();
    for (int i = 0; i < size * 2; i++) {
      c.put(-i - 1, i);
    }
    c.put(new CollidingKey(1), 1);
    c.put(new CollidingKey(2), 2);
    for (int i = 0; i < size * 2; i++) {
      c.put(i, i);
    }
    assertThat(c.containsKey(new CollidingKey(1))).isFalse();
    assertThat(c.containsKey(new CollidingKey(2))).isFalse();
    assertThat(c.asMap()).hasSize(size);
  }

  static final class CollidingKey {

    private final int id;

    CollidingKey(int id) { this.id = id; }

    @Override
    public boolean equals(Object o) {
      return o instanceof CollidingKey && ((CollidingKey) o).id == id;
    }

    @Override
    public int hashCode() { return 4711; }

  }

}
