// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.internal;

import org.cache2k.core.eviction.ColdStorage;
import org.jspecify.annotations.Nullable;

import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.ConfigSection;
import org.cache2k.api.config.CustomizationReferenceSupplier;
import org.cache2k.api.config.CustomizationSupplier;
import org.cache2k.api.config.SectionBuilder;
import org.cache2k.core.StandardCommonMetrics;
import org.cache2k.core.concurrency.ThreadFactoryProvider;

/**
 * @author Jens Wilke
 */
public class InternalConfig implements ConfigSection<InternalConfig, InternalConfig.Builder> {

  private static final CommonMetrics.Updater METRICS_BLACKHOLE = new CommonMetrics.BlackHole();

  private int evictionSegmentCount = Cache2kConfig.UNSET_INT;
  private ColdStorage.@Nullable Factory coldStorage;
  private CustomizationSupplier<ThreadFactoryProvider> threadFactoryProvider =
    new CustomizationReferenceSupplier<>(ThreadFactoryProvider.DEFAULT);
  private CustomizationSupplier<CommonMetrics.Updater> commonMetrics = buildContext -> {
    if (buildContext.getConfig().isDisableStatistics()) {
      return METRICS_BLACKHOLE;
    }
    return new StandardCommonMetrics();
  };

  public CustomizationSupplier<ThreadFactoryProvider> getThreadFactoryProvider() {
    return threadFactoryProvider;
  }

  public void setThreadFactoryProvider(CustomizationSupplier<ThreadFactoryProvider> v) {
    this.threadFactoryProvider = v;
  }

  public ColdStorage.@Nullable Factory getColdStorage() {
    return coldStorage;
  }

  /**
   * @see Builder#coldStorage(ColdStorage.Factory)
   */
  public void setColdStorage(ColdStorage.@Nullable Factory v) {
    coldStorage = v;
  }

  public int getEvictionSegmentCount() {
    return evictionSegmentCount;
  }

  /**
   * @see Builder#evictionSegmentCount(int)
   */
  public void setEvictionSegmentCount(int evictionSegmentCount) {
    this.evictionSegmentCount = evictionSegmentCount;
  }

  public CustomizationSupplier<CommonMetrics.Updater> getCommonMetrics() {
    return commonMetrics;
  }

  public void setCommonMetrics(CustomizationSupplier<CommonMetrics.Updater> commonMetrics) {
    this.commonMetrics = commonMetrics;
  }

  @Override
  public Builder builder() {
    return new Builder(this);
  }

  public static class Builder implements SectionBuilder<Builder, InternalConfig> {

    private final InternalConfig cfg;

    public Builder(InternalConfig cfg) {
      this.cfg = cfg;
    }

    /**
     * Segmentation count for eviction to use instead of the automatic one derived from
     * the system CPU count. Has to be power of two, e.g. 2, 4, 8, etc.
     * Invalid numbers will be replaced by the next higher power of two. Default is 0, no override.
     */
    public Builder evictionSegmentCount(int v) {
      cfg.setEvictionSegmentCount(v);
      return this;
    }

    /**
     * Keep the content of evicted entries in a cold storage per eviction segment, the evicted
     * entry stays in the hash table as a stub and a later operation on the key restores it, see
     * {@link ColdStorage}. Only without eviction listener and weigher.
     */
    public Builder coldStorage(ColdStorage.Factory v) {
      cfg.setColdStorage(v);
      return this;
    }

    public Builder threadFactoryProvider(ThreadFactoryProvider v) {
      cfg.setThreadFactoryProvider(new CustomizationReferenceSupplier<>(v));
      return this;
    }

    public Builder commonMetrics(CommonMetrics.Updater v) {
      cfg.setCommonMetrics(new CustomizationReferenceSupplier<CommonMetrics.Updater>(v));
      return this;
    }

    @Override
    public InternalConfig config() {
      return cfg;
    }
  }

}
