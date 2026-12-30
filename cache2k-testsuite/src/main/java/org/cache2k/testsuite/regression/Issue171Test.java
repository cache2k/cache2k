// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.regression;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.event.CacheEntryRemovedListener;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/**
 * Regression test for {@code computeIfAbsent} exception handling.
 *
 * @author Jens Wilke
 * @link <a href="https://github.com/cache2k/cache2k/issues/171"/>
 */
@Category(FastTests.class)
public class Issue171Test {

  @Test
  public void testNpeWithoutListener() {
    testAndVerifyStacktrace(Cache2kBuilder.of(String.class, String.class)
      .build());
  }

  @Test
  public void testNpeWithListener() {
    testAndVerifyStacktrace(Cache2kBuilder.of(String.class, String.class)
      .addListener((CacheEntryRemovedListener<String, String>) (cache1, cacheEntry) -> {
      })
      .build());
  }

  private static void testAndVerifyStacktrace(Cache<String, String> cache) {
    try {
      String value = null;
      cache.computeIfAbsent("npeKey", s -> value.substring(10));
      fail("this shall not pass");
    } catch (NullPointerException e) {
      assertEquals(Issue171Test.class.getName(), e.getStackTrace()[0].getClassName());
    }
  }

}
