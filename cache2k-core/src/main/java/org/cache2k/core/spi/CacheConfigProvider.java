// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.spi;

import org.cache2k.api.CacheManager;
import org.cache2k.api.config.Cache2kConfig;

/**
 * Plugin interface for the configuration system. Provides a default configuration,
 * which can be different for each manager and additional configuration, for each cache.
 *
 * @author Jens Wilke
 */
public interface CacheConfigProvider {

  /**
   * Name for the default manager for the given class loader.
   */
  String getDefaultManagerName(ClassLoader classLoader);

  /**
   * A new configuration instance for mutation with default values. The default values
   * may differ per manager. The method gets called whenever a new cache is constructed
   * via the builder. If a cache is constructed from a configuration object the method
   * will not be called.
   *
   * @param mgr Manager the new cache will live in
   */
  Cache2kConfig getDefaultConfig(CacheManager mgr);

  /**
   * Called when {@link org.cache2k.api.Cache2kBuilder#build()} was called before the configuration
   * is used to create the cache. If no name was specified in the application, the name in the
   * configuration is null.
   *
   * @param mgr Manager the new cache will live in
   * @param cfg the cache configuration
   */
  <K, V> void augmentConfig(CacheManager mgr, Cache2kConfig<K, V> cfg);

  /**
   * List of cache names found in the configuration.
   */
  Iterable<String> getConfiguredCacheNames(CacheManager mgr);

}
