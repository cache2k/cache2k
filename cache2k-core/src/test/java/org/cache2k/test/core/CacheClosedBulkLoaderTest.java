// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.io.BulkCacheLoader;
import org.cache2k.testing.category.FastTests;
import org.junit.experimental.categories.Category;

import java.util.HashMap;
import java.util.Map;

/**
 * Closed cache operations on a {@link org.cache2k.core.WiredCache} with a bulk loader, which
 * has its own implementations of the bulk operations, e.g. {@code invokeAll}.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class CacheClosedBulkLoaderTest extends CacheClosedTest {

  @Override
  protected Cache2kBuilder<Integer, Integer> builder() {
    return Cache2kBuilder.of(Integer.class, Integer.class)
      .bulkLoader((BulkCacheLoader<Integer, Integer>) keys -> {
        Map<Integer, Integer> result = new HashMap<>();
        for (Integer key : keys) {
          result.put(key, key);
        }
        return result;
      });
  }

  @Override
  protected boolean expectWiredCache() {
    return true;
  }

}
