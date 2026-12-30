// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.addon;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CustomizationSupplier;
import org.cache2k.api.config.ToggleFeature;
import org.cache2k.api.config.WithSection;
import org.cache2k.api.io.AsyncBulkCacheLoader;
import org.cache2k.api.io.AsyncCacheLoader;

/**
 * Wraps a configured {@link AsyncBulkCacheLoader} with a {@link CoalescingBulkLoader}
 * and configures it with {@link CoalescingBulkLoaderConfig}.
 *
 * @author Jens Wilke
 */
public class CoalescingBulkLoaderSupport extends ToggleFeature
  implements WithSection<CoalescingBulkLoaderConfig, CoalescingBulkLoaderConfig.Builder>  {

  private static final CoalescingBulkLoaderConfig DEFAULT_CONFIG = new CoalescingBulkLoaderConfig();

  public static CoalescingBulkLoaderSupport enable(Cache2kBuilder<?, ?> b) {
    return ToggleFeature.enable(b, CoalescingBulkLoaderSupport.class);
  }

  public static void disable(Cache2kBuilder<?, ?> b) {
    b.disable(CoalescingBulkLoaderSupport.class);
  }

  @SuppressWarnings("unchecked")
  @Override
  protected <K, V> void doEnlist(CacheBuildContext<K, V> ctx) {
    CustomizationSupplier<? extends AsyncCacheLoader<?, ?>> originalLoaderSupplier =
      ctx.getConfig().getAsyncLoader();
    if (originalLoaderSupplier == null) {
      throw bulkLoaderNeeded();
    }
    CustomizationSupplier<AsyncCacheLoader<K, V>> xy = buildContext -> {
      AsyncCacheLoader<?, ?> loader = buildContext.createCustomization(originalLoaderSupplier);
      if (!(loader instanceof AsyncBulkCacheLoader)) {
        throw bulkLoaderNeeded();
      }
      CoalescingBulkLoaderConfig config =
        ctx.getConfig().getSections().getSection(CoalescingBulkLoaderConfig.class, DEFAULT_CONFIG);
      return new CoalescingBulkLoader<K, V>((AsyncBulkCacheLoader<K, V>) loader, buildContext.getTimeReference(),
        config.getMaxDelay(), config.getMaxBatchSize(), config.isRefreshOnly());
    };
    ctx.getConfig().setAsyncLoader(xy);
  }

  private IllegalArgumentException bulkLoaderNeeded() {
    return new IllegalArgumentException(this.getClass().getName()
      + " requires a configured bulk loader");
  }

  @Override
  public Class<CoalescingBulkLoaderConfig> getConfigClass() {
    return CoalescingBulkLoaderConfig.class;
  }

}
