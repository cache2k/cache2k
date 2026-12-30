// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheManager;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.core.spi.CacheConfigProvider;

import java.util.Collections;

/**
 * The configuration via XML can be removed (e.g. via ProGuard in Android environments).
 * This is a dummy placeholder.
 *
 * @author Jens Wilke
 */
public class DummyConfigProvider implements CacheConfigProvider {

  @Override
  public String getDefaultManagerName(ClassLoader classLoader) {
    return null;
  }

  @Override
  public Cache2kConfig getDefaultConfig(CacheManager mgr) {
    return new Cache2kConfig();
  }

  @Override
  public <K, V> void augmentConfig(CacheManager mgr, Cache2kConfig<K, V> cfg) { }

  @Override
  public Iterable<String> getConfiguredCacheNames(CacheManager mgr) {
    return Collections.emptyList();
  }

}
