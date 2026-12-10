// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core.expiry;

import org.cache2k.testing.category.FastTests;
import org.junit.Before;
import org.junit.experimental.categories.Category;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class FastAllMutatorsExpireWiredCacheTest extends AllMutatorsExpireWiredCacheTest {

  @Before
  public void setUp() {
    enableFastClock();
  }

  public FastAllMutatorsExpireWiredCacheTest(Pars p) {
    super(p);
  }

}
