// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.micrometer;

import io.micrometer.core.instrument.MeterRegistry;
import org.cache2k.api.config.SectionBuilder;
import org.cache2k.api.config.CustomizationReferenceSupplier;
import org.cache2k.api.config.CustomizationSupplier;
import org.cache2k.api.config.ConfigSection;

/**
 * Configuration section for micrometer. This allows configuring the registry
 * in a global configuration and then switch on and off micrometer reporting
 * on a individual cache basis.
 *
 * @author Jens Wilke
 */
public class MicrometerConfig
  implements ConfigSection<MicrometerConfig, MicrometerConfig.Builder> {

  private CustomizationSupplier<MeterRegistry> registry =
    GlobalRegistrySupplier.INSTANCE;

  /**
   * See {@link Builder#registry(MeterRegistry)}
   */
  public CustomizationSupplier<MeterRegistry> getRegistry() {
    return registry;
  }

  /**
   * See {@link Builder#registry(MeterRegistry)}
   */
  public void setRegistry(CustomizationSupplier<MeterRegistry> meterRegistry) {
    this.registry = meterRegistry;
  }

  @Override
  public MicrometerConfig.Builder builder() {
    return new Builder(this);
  }

  public static final class Builder implements SectionBuilder<Builder, MicrometerConfig> {

    private final MicrometerConfig config;

    private Builder(MicrometerConfig config) {
      this.config = config;
    }

    /**
     * Set the meter registry to use for the cache instance.
     */
    public Builder registry(MeterRegistry registry) {
      config.setRegistry(new CustomizationReferenceSupplier<>(registry));
      return this;
    }

    /**
     * Bind this cache instance to the global meter registry.
     */
    public Builder useGlobalRegistry() {
      config.setRegistry(GlobalRegistrySupplier.INSTANCE);
      return this;
    }

    @Override
    public MicrometerConfig config() {
      return config;
    }

  }

}
