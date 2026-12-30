// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.internal;

import org.cache2k.api.CacheManager;
import org.jspecify.annotations.Nullable;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CustomizationSupplier;
import org.cache2k.api.operation.Scheduler;
import org.cache2k.api.operation.TimeReference;

import java.util.concurrent.Executor;

/**
 * Context information when a cache is build.
 *
 * @author Jens Wilke
 */
public interface InternalCacheBuildContext<K, V> extends CacheBuildContext<K, V> {

  /**
   * The time reference for the cache.
   */
  @Override
  TimeReference getTimeReference();

  @Override
  Executor getExecutor();

  /**
   * Create a new scheduler instance which must be closed.
   */
  Scheduler createScheduler();

  /**
   * Cache configuration.
   */
  Cache2kConfig<K, V> getConfig();

  /**
   * The cache manager.
   */
  CacheManager getCacheManager();

  /**
   * Create the customization. Return fallback if supplier is null.
   */
  default <T> T createCustomization(CustomizationSupplier<? extends T> supplier, T fallback) {
    assert fallback != null;
    if (supplier == null) { return fallback; }
    return createCustomization(supplier);
  }

  /**
   * Create the customization. Returns null if supplier is null.
   */
  @Nullable <T> T createCustomization(CustomizationSupplier<T> supplier);

  default <T> T createCustomization(CustomizationSupplier<? extends T> supplier,
                                    CustomizationSupplier<? extends T> fallback) {
    assert fallback != null;
    if (supplier == null) { return createCustomization(fallback); }
    return createCustomization(supplier);
  }

  InternalConfig INTERNAL_CONFIG_DEFAULT = new InternalConfig();

  /**
   * Return internal config section or default fallback.
   */
  default InternalConfig internalConfig() {
    InternalConfig cfg = getConfig().getSections().getSection(InternalConfig.class);
    if (cfg == null) {
      cfg = INTERNAL_CONFIG_DEFAULT;
    }
    return cfg;
  }

}
