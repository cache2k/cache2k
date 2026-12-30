// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.api;

import java.util.Map;
import java.util.function.Supplier;

import com.google.common.collect.testing.MapTestSuiteBuilder;
import org.cache2k.api.Cache2kBuilder;

import com.google.common.collect.testing.ConcurrentMapTestSuiteBuilder;
import com.google.common.collect.testing.TestStringMapGenerator;
import com.google.common.collect.testing.features.CollectionFeature;
import com.google.common.collect.testing.features.CollectionSize;
import com.google.common.collect.testing.features.MapFeature;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;
import org.cache2k.api.event.CacheEntryRemovedListener;
import org.cache2k.testing.category.FastTests;
import org.junit.experimental.categories.Category;

/**
 * Test details of {@link org.cache2k.api.Cache#asMap}. Contributed by Ben Manes.
 *
 * @see <a href="https://github.com/cache2k/cache2k/issues/174">Github issue #174</a>
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class MapTest extends TestCase {

  public static Test suite() {
    TestSuite suite = new TestSuite();
    suite.addTest(suite("cache2k", () -> {
      return new Cache2kBuilder<String, String>() {};
    }));
    suite.addTest(suite("cache2k_wired", () -> {
      return new Cache2kBuilder<String, String>() {}.setup(MapTest::enforceWired);
    }));
    return suite;
  }

  /**
   * Add a listener to enforce wired cache implementation.
   */
  private static void enforceWired(Cache2kBuilder<?, ?> builder) {
    builder.addListener((CacheEntryRemovedListener) (cache, entry) -> { });
  }

  private static Test suite(String name, Supplier<Cache2kBuilder<String, String>> supplier) {
    MapTestSuiteBuilder<String, String> suite =
      ConcurrentMapTestSuiteBuilder.using(new TestStringMapGenerator() {
          @Override protected Map<String, String> create(Map.Entry<String, String>[] entries) {
            Map<String, String> map = supplier.get().build().asMap();
            for (Map.Entry<String, String> entry : entries) {
              map.put(entry.getKey(), entry.getValue());
            }
            return map;
          }
        })
        .named(name)
        .withFeatures(
            MapFeature.GENERAL_PURPOSE,
            MapFeature.ALLOWS_NULL_ENTRY_QUERIES,
            CollectionFeature.SUPPORTS_ITERATOR_REMOVE,
            CollectionSize.ANY);
    return suite.createTestSuite();
  }

}
