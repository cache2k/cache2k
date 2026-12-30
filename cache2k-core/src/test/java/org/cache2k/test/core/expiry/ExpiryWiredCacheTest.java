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
public class ExpiryWiredCacheTest extends ExpiryTest {

  @Override
  protected <K, T> Cache2kBuilder<K, T> builder(Class<K> k, Class<T> t) {
    return StaticUtil.enforceWiredCache(super.builder(k, t));
  }

}
