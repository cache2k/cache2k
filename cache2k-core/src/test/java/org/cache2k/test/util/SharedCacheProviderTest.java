// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.util;

import net.jcip.annotations.NotThreadSafe;
import org.cache2k.api.Cache;
import org.cache2k.testing.category.FastTests;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.junit.rules.TestRule;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
@NotThreadSafe @Category(FastTests.class)
public class SharedCacheProviderTest {

  @SuppressWarnings("Convert2Diamond") // needs Java 9
  @ClassRule
  public static CacheRule<Integer, Integer> target = new CacheRule<Integer, Integer>() { };

  @Rule
  public TestRule alsoPerMethod = target;

  Cache<Integer, Integer> cache = target.cache();

  @Test
  public void test() {
    assertThat(target.cache().getName()).isEqualTo("org.cache2k.test.util.SharedCacheProviderTest");
  }

  @Test
  public void testEmptyAndPut() {
    assertThat(cache.entries().iterator().hasNext()).isFalse();
    cache.put(1,2);
  }

  @Test
  public void testEmptyAndPut2() {
    assertThat(cache.entries().iterator().hasNext()).isFalse();
    cache.put(1,2);
  }

}
