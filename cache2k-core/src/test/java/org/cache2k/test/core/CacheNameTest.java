// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheManager;
import org.cache2k.testing.category.FastTests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.Cache2kBuilder.forUnknownTypes;
import static org.cache2k.api.CacheManager.getInstance;

import org.junit.Test;
import org.junit.experimental.categories.Category;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class CacheNameTest {

  /**
   * Needed by JSR107 TCK tests, e.g.: org.jsr107.tck.CacheManagerTest@6fc6f14e
   */
  @Test
  public void atCharacter() {
    Cache2kBuilder.forUnknownTypes().name("CacheNameTest@").build().close();
  }

  /**
   * Needed by JSR107 annotations that create a cache name with
   * {@code org.example.KeyClass,org.example.ValueClass}
   */
  @Test
  public void commaCharacter() {
    Cache2kBuilder.forUnknownTypes().name("CacheNameTest,").build().close();
  }

  /**
   * Needed by JSR107 TCK
   */
  @Test
  public void spaceCharacter() {
    Cache2kBuilder.forUnknownTypes().name("CacheNameTest space").build().close();
  }

  @Test
  public void managerNameInToString() {
    final String _MANAGER_NAME = "managerNameInToString123";
    CacheManager cm = getInstance(_MANAGER_NAME);
    Cache c = forUnknownTypes().manager(cm).build();
    assertThat(c.toString()).contains(_MANAGER_NAME);
    cm.close();
  }

}
