// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.util;

import org.cache2k.api.Cache;
import org.junit.Rule;
import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class PerMethodCacheProviderTest {

  @SuppressWarnings("Convert2Diamond") // needs Java 9
  @Rule
  public CacheRule<Integer, Integer> target = new CacheRule<Integer, Integer>() { };

  @Test
  public void testName() {
    Cache<Integer, Integer> c = target.cache();
    assertThat(c.getName()).isEqualTo("org.cache2k.test.util.PerMethodCacheProviderTest.testName");
  }

  @Test
  public void testClose() {
    target.config(b -> b.entryCapacity(123));
    Cache<Integer, Integer> c = target.cache();
    c.close();
  }

}
