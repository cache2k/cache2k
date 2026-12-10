// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.testing.category.FastTests;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static java.util.Collections.singleton;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class CacheClosedTest {

  static final Integer VALUE = 1;
  static final Integer KEY = 1;
  static Cache<Integer, Integer> cache;

  @BeforeClass
  public static void setUp() {
    cache = Cache2kBuilder
      .of(Integer.class, Integer.class)
      .name(CacheClosedTest.class)
      .eternal(true)
      .entryCapacity(1000)
      .build();
    cache.close();
  }

  @Test(expected = IllegalStateException.class)
  public void get() {
    cache.get(KEY);
  }

  @Test(expected = IllegalStateException.class)
  public void peek() {
    cache.peek(KEY);
  }

  @Test(expected = IllegalStateException.class)
  public void peekAndRemove() {
    cache.peekAndRemove(KEY);
  }

  @Test(expected = IllegalStateException.class)
  public void peekAll() {
    cache.peekAll(singleton(KEY));
  }

  @Test(expected = IllegalStateException.class)
  public void peekAndPut() {
    cache.peekAndPut(KEY, VALUE);
  }

  @Test(expected = IllegalStateException.class)
  public void peekAndReplace() {
    cache.peekAndReplace(KEY, VALUE);
  }

  /*
   * TODO-B: add tests for remaining methods.
   */

}
