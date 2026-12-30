// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.testing.category.FastTests;
import org.junit.experimental.categories.Category;

/**
 * Closed cache operations on a {@link org.cache2k.core.WiredCache}, enforced by a listener.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class CacheClosedWiredCacheTest extends CacheClosedTest {

  @Override
  protected Cache2kBuilder<Integer, Integer> builder() {
    return StaticUtil.enforceWiredCache(super.builder());
  }

  @Override
  protected boolean expectWiredCache() {
    return true;
  }

}
