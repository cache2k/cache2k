// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.testing.category.FastTests;
import org.cache2k.test.util.CacheRule;
import org.cache2k.test.util.IntCacheRule;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.experimental.categories.Category;

import static org.cache2k.test.core.StaticUtil.*;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class RejectNullValueWiredCacheTest extends RejectNullValueTest {

  @ClassRule
  public static final CacheRule<Integer, Integer> staticTarget = new IntCacheRule()
    .config(b -> {
      configureRejectNull(b);
      enforceWiredCache(b);
    });

  @Before
  public void setup() {
    target = staticTarget;
  }

}
