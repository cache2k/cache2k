// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.addon;

import org.cache2k.api.config.ConfigSection;
import org.cache2k.api.config.SectionBuilder;

import java.util.concurrent.TimeUnit;

/**
 * Configuration options for {@link CoalescingBulkLoaderSupport}.
 *
 * @author Jens Wilke
 */
public class CoalescingBulkLoaderConfig
  implements ConfigSection<CoalescingBulkLoaderConfig, CoalescingBulkLoaderConfig.Builder> {

  private long maxDelay = 100;
  private int maxBatchSize = 100;
  private boolean refreshOnly = true;

  public long getMaxDelay() {
    return maxDelay;
  }

  /**
   * Delay in milliseconds.
   *
   * @see Builder#maxDelay(long, TimeUnit)
   */
  public void setMaxDelay(long maxDelay) {
    this.maxDelay = maxDelay;
  }

  public int getMaxBatchSize() {
    return maxBatchSize;
  }

  public void setMaxBatchSize(int maxBatchSize) {
    this.maxBatchSize = maxBatchSize;
  }

  public boolean isRefreshOnly() {
    return refreshOnly;
  }

  public void setRefreshOnly(boolean refreshOnly) {
    this.refreshOnly = refreshOnly;
  }

  @Override
  public Builder builder() {
    return new Builder(this);
  }

  public static class Builder implements SectionBuilder<Builder, CoalescingBulkLoaderConfig> {

    private final CoalescingBulkLoaderConfig config;

    public Builder(CoalescingBulkLoaderConfig config) {
      this.config = config;
    }

    /**
     * Maximum timespan a load request may be delayed before its sent to the loader.
     * Default is 100 milliseconds.
     */
    public Builder maxDelay(long duration, TimeUnit unit) {
      config.setMaxDelay(unit.toMillis(duration));
      return this;
    }

    /**
     * If the number of entries waiting for sending to the loader is reached the
     * loader will be called even the delay timespan is not reached yet.
     * Default is 100.
     */
    public Builder maxBatchSize(int v) {
      config.setMaxBatchSize(v);
      return this;
    }

    /**
     * Only do coalesce for refresh ahead requests, user requests will be executed
     * immediately. Default is {@code true}.
     */
    public Builder refreshOnly(boolean v) {
      config.setRefreshOnly(v);
      return this;
    }

    @Override
    public CoalescingBulkLoaderConfig config() {
      return config;
    }
  }

}
