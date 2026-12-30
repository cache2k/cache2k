// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.micrometer;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CustomizationSupplier;

/**
 * @author Jens Wilke
 */
public final class GlobalRegistrySupplier implements CustomizationSupplier<MeterRegistry> {

  public static final GlobalRegistrySupplier INSTANCE = new GlobalRegistrySupplier();

  @Override
  public MeterRegistry supply(CacheBuildContext buildContext) {
    return Metrics.globalRegistry;
  }

}
