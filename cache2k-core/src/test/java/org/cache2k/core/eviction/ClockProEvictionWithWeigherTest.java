// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.Cache;
import org.cache2k.testing.category.FastTests;
import org.junit.experimental.categories.Category;

/**
 * Run simple access patterns that provide test coverage on the clock pro
 * eviction. Tests with weigher. A weigher returning a weight of 1 is expected
 * to produce the identical results like working with entry counts.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class ClockProEvictionWithWeigherTest extends ClockProEvictionTest {

  protected Cache<Integer, Integer> provideCache(long size) {
    return builder(Integer.class, Integer.class)
      .eternal(true)
      .entryCapacity(-1) // reset capacity, capacity is already set via builder()
      .weigher((key, value) -> 1)
      .maximumWeight(size)
      .build();
  }

}
