// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.addon;

import org.jspecify.annotations.Nullable;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CustomizationSupplier;
import org.cache2k.api.config.WithSection;
import org.cache2k.api.io.ResiliencePolicy;
import org.cache2k.api.operation.TimeReference;

import java.time.Duration;

import static org.cache2k.api.config.Cache2kConfig.EXPIRY_ETERNAL;
import static org.cache2k.api.config.Cache2kConfig.UNSET_LONG;

/**
 * Supplier for a {@link UniversalResiliencePolicy}. The supplier can be used to
 * enable resilience and derive useful values from the basic cache configuration.
 *
 * @author Jens Wilke
 */
public class UniversalResilienceSupplier<K, V> implements
  CustomizationSupplier<ResiliencePolicy<K, V>>,
  WithSection<UniversalResilienceConfig, UniversalResilienceConfig.Builder> {

  private static final UniversalResilienceConfig DEFAULT_CONFIG = new UniversalResilienceConfig();

  @Override
  public ResiliencePolicy<K, V> supply(CacheBuildContext buildContext) {
    Cache2kConfig<K, V> rootCfg = buildContext.getConfig();
    return supplyPolicy(buildContext.getTimeReference(), rootCfg);
  }

  static <K, V> ResiliencePolicy<K, V> supplyPolicy(TimeReference clock, Cache2kConfig<K, V> rootCfg) {
    UniversalResilienceConfig cfg =
      rootCfg.getSections().getSection(UniversalResilienceConfig.class, DEFAULT_CONFIG);
    long resilienceDuration = toMillis(clock, cfg.getResilienceDuration());
    long retryInterval = toMillis(clock, cfg.getRetryInterval());
    Duration expireAfterWrite = rootCfg.getExpireAfterWrite();
    if (expireAfterWrite == null && rootCfg.isEternal()) {
      expireAfterWrite = EXPIRY_ETERNAL;
    }
    long maxRetryInterval = toMillis(clock, cfg.getMaxRetryInterval());
    if (resilienceDuration == UNSET_LONG) {
      if (expireAfterWrite == EXPIRY_ETERNAL) {
        resilienceDuration = 0;
      } else {
        if (expireAfterWrite != null) {
          resilienceDuration = expireAfterWrite.toMillis();
        } else {
          resilienceDuration = UNSET_LONG;
        }
      }
    } else {
      if (maxRetryInterval == UNSET_LONG) {
        maxRetryInterval = resilienceDuration;
      }
    }
    if (maxRetryInterval == UNSET_LONG && retryInterval == UNSET_LONG) {
      maxRetryInterval = resilienceDuration;
    }
    if (retryInterval == UNSET_LONG) {
      retryInterval = resilienceDuration * cfg.getRetryPercentOfResilienceDuration() / 100;
      retryInterval = Math.min(retryInterval, maxRetryInterval);
      if (cfg.getMinRetryInterval() != null) {
        retryInterval = Math.max(cfg.getMinRetryInterval().toMillis(), retryInterval);
      }
    }
    if (retryInterval > maxRetryInterval) {
      maxRetryInterval = retryInterval;
    }
    if (maxRetryInterval > resilienceDuration && resilienceDuration != 0) {
      resilienceDuration = maxRetryInterval;
    }
    if (resilienceDuration == 0 && retryInterval == 0) {
      return ResiliencePolicy.disabledPolicy();
    }
    UniversalResiliencePolicy<K, V> policy =
      new UniversalResiliencePolicy<>(
        resilienceDuration, maxRetryInterval, retryInterval,
        cfg.getBackoffMultiplier());
    return policy;
  }

  /**
   * Convert duration to millis. Duration is capped to Long.MAX_VALUE by config.
   */
  private static long toMillis(TimeReference clock, @Nullable Duration d) {
    if (d == null) {
      return UNSET_LONG;
    }
    return clock.toTicks(d);
  }

  @Override
  public Class<UniversalResilienceConfig> getConfigClass() {
    return UniversalResilienceConfig.class;
  }

}
