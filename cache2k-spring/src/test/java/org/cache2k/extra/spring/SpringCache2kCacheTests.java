// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.spring;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

/**
 * Execute spring test suite.
 *
 * @author Jens Wilke
 */
public class SpringCache2kCacheTests extends AbstractCacheTests<SpringCache2kCache> {

  private Cache<?, ?> nativeCache;
  private SpringCache2kCache cache;
  private SpringCache2kCacheManager manager;

  @BeforeEach
  public void setUp() {
    manager = new SpringCache2kCacheManager();
    cache = manager.getCache(CACHE_NAME);
    nativeCache = cache.getNativeCache();
  }

  @AfterEach
  public void tearDown() {
    manager.destroy();
  }

  @Override
  protected SpringCache2kCache getCache() {
    return cache;
  }

  @Override
  protected Cache<?, ?> getNativeCache() {
    return nativeCache;
  }

}
