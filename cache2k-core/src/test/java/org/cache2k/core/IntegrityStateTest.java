// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class IntegrityStateTest {

  @Test
  public void initial() {
    IntegrityState is = new IntegrityState();
    assertThat(is.isFailure()).isFalse();
    assertThat(is.getFailingChecks()).isEqualTo("");
  }

  @Test
  public void allOkay() {
    IntegrityState is = new IntegrityState()
      .check("boolean", true)
      .check("boolean", "why", true)
      .checkEquals("int", 1, 1)
      .checkEquals("long", (long) 1, 1);
    assertThat(is.isFailure()).isFalse();
    assertThat(is.getFailingChecks()).isEqualTo("");
  }

  @Test
  public void allFail() {
    IntegrityState is = new IntegrityState()
      .check("boolean1", false)
      .group("")
      .check("boolean2", "why", false)
      .group(null)
      .check("boolean3", false)
      .checkEquals("int", 1, 2)
      .checkEquals("long", (long) 1, 2)
      .group("group2")
      .checkEquals("int", 1, 2)
      .checkEquals("long", (long) 1, 2);
    assertThat(is.isFailure()).isTrue();
    assertThat(is.getFailingChecks())
      .isEqualTo("boolean1, boolean2(why), boolean3, int(1==2), long(1==2), " +
          "group2:int(1==2), group2:long(1==2)");
  }

  /**
   * A check without a name is named by its number.
   */
  @Test
  public void checkWithoutName() {
    IntegrityState is = new IntegrityState()
      .check(null, false)
      .check("", false);
    assertThat(is.getFailingChecks()).isEqualTo("test#0, test#1");
  }

  @Test
  public void throwError() {
    IntegrityState is = new IntegrityState()
      .check("boolean", false);
    Cache<?, ?> cache = Cache2kBuilder.forUnknownTypes().build();
    assertThatCode(() ->
      HeapCache.throwErrorOnIntegrityFailure(is, (InternalCache) cache))
      .isInstanceOf(Error.class);
    cache.close();;
  }

}
