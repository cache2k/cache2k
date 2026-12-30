// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.testing.category.FastTests;
import org.junit.experimental.categories.Category;

/**
 * Test ConcurrentMap methods with cache.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class ConcurrentMapWithCacheTest extends ConcurrentMapTest {

  Cache<Integer, String> cache;

  @Override
  public void setUp() {
    cache = Cache2kBuilder.of(Integer.class, String.class)
      .name(this.getClass().getName()).eternal(true)
      .build();
    map = cache.asMap();
  }

  @Override
  public void tearDown() {
    cache.close();
    map = null;
    cache = null;
  }

}
