// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress.expiry;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.testsuite.support.StaticUtil;
import org.cache2k.testing.category.SlowTests;
import org.junit.experimental.categories.Category;

/**
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class ExpiryStressWiredCacheIT extends ExpiryStressIT {

  @Override
  protected void applyAdditionalOptions(Cache2kBuilder b) {
    StaticUtil.enforceWiredCache(b);
  }

}
