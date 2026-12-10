// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core.expiry;

import org.cache2k.testing.category.FastTests;
import org.junit.Before;
import org.junit.experimental.categories.Category;

/**
 * Slow expiry tests with simulated clock.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class FastExpiryTest extends SlowExpiryTest {

  @Before
  public void setUp() {
    enableFastClock();
  }

}
