// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.Cache;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.ConcurrentMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.cache2k.Cache2kBuilder.of;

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

}
