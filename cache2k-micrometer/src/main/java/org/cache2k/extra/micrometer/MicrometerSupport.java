// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.micrometer;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CustomizationReferenceSupplier;
import org.cache2k.api.config.ToggleFeature;
import org.cache2k.api.config.WithSection;
import org.cache2k.api.event.CacheCreatedListener;

import java.util.concurrent.CompletableFuture;

/**
 * Automatically binds to the micrometer registry supplied by the configuration.
 * The binding is omitted if monitoring is disabled.
 *
 * @author Jens Wilke
 */
public class MicrometerSupport
  extends ToggleFeature implements WithSection<MicrometerConfig, MicrometerConfig.Builder> {

  public static MicrometerSupport enable(Cache2kBuilder<?, ?> b) {
    return ToggleFeature.enable(b, MicrometerSupport.class);
  }

  public static void disable(Cache2kBuilder<?, ?> b) {
    b.disable(MicrometerSupport.class);
  }

  @Override
  protected <K, V> void doEnlist(CacheBuildContext<K, V> ctx) {
    if (ctx.getConfig().isDisableMonitoring()) {
      return;
    }
    ctx.getConfig().getLifecycleListeners().add(new CustomizationReferenceSupplier<>(LISTENER));
  }

  @Override
  public Class<MicrometerConfig> getConfigClass() {
    return MicrometerConfig.class;
  }

  private static final MicrometerConfig DEFAULT_CONFIG = new MicrometerConfig();
  private static final CacheCreatedListener LISTENER = new CacheCreatedListener() {

    @Override
    public <K, V> CompletableFuture<Void> onCacheCreated(Cache<K, V> cache,
                                                         CacheBuildContext<K, V> ctx) {
      MicrometerConfig config =
        ctx.getConfig().getSections().getSection(MicrometerConfig.class, DEFAULT_CONFIG);
      Cache2kCacheMetrics.monitor(ctx.createCustomization(config.getRegistry()), cache);
      return null;
    }
  };

}
