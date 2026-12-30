// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.assertj.core.api.Assertions;
import org.cache2k.api.Cache;
import org.cache2k.api.CacheManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.Cache2kBuilder.forUnknownTypes;
import static org.cache2k.api.CacheManager.STANDARD_DEFAULT_MANAGER_NAME;
import static org.cache2k.api.CacheManager.getInstance;

import org.cache2k.core.log.Log;
import org.junit.jupiter.api.Test;

/**
 * @author Jens Wilke
 */
public class CacheManagerInitTest {

  public static final String OTHER_DEFAULT_CACHE_MANAGER_NAME = "main";

  static {
    CacheManager.setDefaultName(OTHER_DEFAULT_CACHE_MANAGER_NAME);
  }

  public static void setupOtherDefaultManagerName() { }

  @Test
  public void differentCacheManagerName() {
    assertThat(OTHER_DEFAULT_CACHE_MANAGER_NAME).isEqualTo(getInstance().getName());
    assertThat(STANDARD_DEFAULT_MANAGER_NAME).isNotEqualTo(OTHER_DEFAULT_CACHE_MANAGER_NAME);
  }

  /**
   * After the cache manager is closed, creating a cache, will create a new cache manager.
   */
  @Test
  public void closeAll() {
    CacheManager cm1 = getInstance();
    CacheManager.closeAll();
    Cache c = forUnknownTypes().name("xy").build();
    assertThat(cm1).isNotSameAs(c.getCacheManager());
    assertThat(c.getCacheManager().getName()).isEqualTo(OTHER_DEFAULT_CACHE_MANAGER_NAME);
    c.close();
  }

  @Test
  public void suppressionCounterInUse() {
    Log l = Log.getLog(CacheManagerInitTest.class);
    Assertions.assertThat(l).isInstanceOf(Log.SuppressionCounter.class);
  }

}
