// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.jmx;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.ToggleFeature;

/**
 * Adds optional support for JMX.
 *
 * <p>Registering a name may fail because cache manager names may be identical in different
 * class loaders.
 */
public final class JmxSupport extends ToggleFeature {

  /**
   * Enable JMX monitoring.
   */
  public static void enable(Cache2kBuilder<?, ?> builder) {
    builder.enable(JmxSupport.class);
  }

  /**
   * Disable JMX monitoring.
   */
  public static void disable(Cache2kBuilder<?, ?> builder) {
    builder.disable(JmxSupport.class);
  }

  /**
   * If enabled register lifecycle listeners so we get called as soon as the cache
   * is build or closed.
   */
  @Override
  public <K, V> void doEnlist(CacheBuildContext<K, V> ctx) {
    Cache2kConfig<?, ?> cfg = ctx.getConfig();
    if (cfg.isDisableMonitoring()) {
      return;
    }
    cfg.getLifecycleListeners().add(LifecycleListener.SUPPLIER);
  }

}
