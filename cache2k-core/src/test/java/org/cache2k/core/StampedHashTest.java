// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

/**
 * @author Jens Wilke
 */
@SuppressWarnings("rawtypes")
@Category(FastTests.class)
public class StampedHashTest {

  /**
   * Test expansion and possible integer overflow when calculating maxfill
   *
   * @see <a href="https://github.com/cache2k/cache2k/issues/111">GH#111</a>
   */
  @Test
  public void testExpansion() {
    StampedHash ht = new StampedHash(null);
    for (int i = 0; i < 20; i++) {
      ht.runTotalLocked(() -> {
        ht.rehash();
        return null;
      });
      assertThat(ht.getSegmentMaxFill() >= 0).isTrue();
    }
  }

}
