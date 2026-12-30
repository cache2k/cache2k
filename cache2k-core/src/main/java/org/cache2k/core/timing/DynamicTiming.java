// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.api.CacheEntry;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.CacheType;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.core.internal.InternalCacheCloseContext;
import org.cache2k.core.Entry;
import org.cache2k.api.expiry.ExpiryPolicy;
import org.cache2k.api.expiry.ValueWithExpiryTime;
import org.cache2k.api.io.ResiliencePolicy;

/**
 * Timing handler with expiry policy.
 *
 * @author Jens Wilke
 */
class DynamicTiming<K, V> extends StaticTiming<K, V> {

  private final ExpiryPolicy<K, V> expiryPolicy;

  DynamicTiming(InternalCacheBuildContext<K, V> buildContext,
                ResiliencePolicy<K, V> resiliencePolicy) {
    super(buildContext, resiliencePolicy);
    expiryPolicy = constructPolicy(buildContext);
  }

  @SuppressWarnings({"unchecked", "ConstantConditions"})
  private static <K, V> ExpiryPolicy<K, V> constructPolicy(
    InternalCacheBuildContext<K, V> buildContext) {
    Cache2kConfig<K, V> cfg = buildContext.getConfig();
    CacheType<V> valueType = cfg.getValueType();
    if (valueType != null &&
      ValueWithExpiryTime.class.isAssignableFrom(valueType.getType()) &&
      cfg.getExpiryPolicy() == null) {
      return (ExpiryPolicy<K, V>) ENTRY_EXPIRY_CALCULATOR_FROM_VALUE;
    }
    return (ExpiryPolicy<K, V>) buildContext.createCustomization(cfg.getExpiryPolicy());
  }

  long calcExpiry(K key, V value, long now, CacheEntry<K, V> entry) {
    return calcExpiry(
      key, value, now, entry,
      expiryPolicy, expiryTicks, sharpExpiry);
  }

  public long calculateExpiry(Entry<K, V> entry, V value, long loadTime) {
    if (!entry.isVirgin()) {
      return calcExpiry(entry.getKey(), value, loadTime,
        entry.getInspectionEntry());
    } else {
      return calcExpiry(entry.getKey(), value, loadTime, null);
    }
  }

  @Override
  public synchronized void close(InternalCacheCloseContext closeContext) {
    super.close(closeContext);
    if (expiryPolicy != refreshAheadPolicy) {
      closeContext.closeCustomization(expiryPolicy, "expiryPolicy");
    }
  }

}
