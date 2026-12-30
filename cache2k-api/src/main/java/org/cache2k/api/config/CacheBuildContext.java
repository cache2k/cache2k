// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

import org.cache2k.api.CacheManager;
import org.cache2k.api.operation.TimeReference;

import java.util.concurrent.Executor;

/**
 * Access to configuration and cache manager properties during the construction of
 * the cache object.
 *
 * @author Jens Wilke
 */
public interface CacheBuildContext<K, V> {

  /**
   * Assigned cache manager. This can be useful to retrieve resources
   * via the properties {@link CacheManager#getProperties()}
   */
  CacheManager getCacheManager();

  /**
   * The cache name. Always identical to {@link Cache2kConfig#getName()}
   */
  String getName();

  /**
   * Time reference to use for this cache instance.
   *
   * @throws IllegalStateException if this method is called within the supplier of
   *                               the time reference or executor.
   */
  TimeReference getTimeReference();

  /**
   * Executor to use for this cache instance.
   *
   * @throws IllegalStateException if this method is called within the supplier of
   *                               the time reference or executor.
   */
  Executor getExecutor();

  /**
   * The effective cache configuration. The data is only valid within the call.
   * Customizations must copy the relevant configuration parameters and not hold a
   * reference to the configuration object.
   */
  Cache2kConfig<K, V> getConfig();

  <T> T createCustomization(CustomizationSupplier<T> supplier);

}
