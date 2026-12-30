// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core.expiry;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.test.core.StaticUtil;
import org.cache2k.testing.category.FastTests;
import org.junit.experimental.categories.Category;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class FastExpiryWiredCacheTest extends FastExpiryTest {

  @Override
  protected void applyAdditionalOptions(Cache2kBuilder b) {
    StaticUtil.enforceWiredCache(b);
  }

}
