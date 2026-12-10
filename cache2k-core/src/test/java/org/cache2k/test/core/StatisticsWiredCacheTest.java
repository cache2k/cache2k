// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.Cache2kBuilder;
import org.cache2k.testing.category.FastTests;
import org.junit.experimental.categories.Category;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class StatisticsWiredCacheTest extends StatisticsTest {

  @Override
  protected void applyAdditionalOptions(Cache2kBuilder b) {
    super.applyAdditionalOptions(b);
    StaticUtil.enforceWiredCache(b);
  }

}
