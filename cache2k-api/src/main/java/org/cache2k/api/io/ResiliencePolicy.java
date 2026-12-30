// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.io;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheEntry;
import org.cache2k.api.DataAwareCustomization;
import org.cache2k.api.expiry.ExpiryPolicy;
import org.cache2k.api.expiry.ExpiryTimeValues;

import java.util.concurrent.TimeUnit;

/**
 * Controls how to deal with loader exceptions in a read through configuration.
 * An exception can be cached and propagated or the cache can fall back to the
 * currently cached value if a previous load attempt did complete successful.
 *
 * @author Jens Wilke
 * @since 2
 */
public interface ResiliencePolicy<K, V> extends ExpiryTimeValues, DataAwareCustomization<K, V> {

  /**
   * A policy always returning zero, thus disabling resilience features. This is also used
   * as default when no resilience policy is set.
   */
  @SuppressWarnings("Convert2Diamond") // needs Java 9
  ResiliencePolicy<?, ?> DISABLED_POLICY = new ResiliencePolicy<Object, Object>() {
    @Override
    public long suppressExceptionUntil(Object key, LoadExceptionInfo<Object, Object> loadExceptionInfo,
                                       CacheEntry<Object, Object> cachedEntry) {
      return NOW;
    }

    @Override
    public long retryLoadAfter(Object key, LoadExceptionInfo<Object, Object> loadExceptionInfo) {
      return NOW;
    }
  };

  @SuppressWarnings("unchecked")
  static <K, V> ResiliencePolicy<K, V> disabledPolicy() {
    return (ResiliencePolicy<K, V>) DISABLED_POLICY;
  }

  static <K, V> void disable(Cache2kBuilder<K, V> b) {
    b.config().setResiliencePolicy(null);
  }

  /**
   * Called after the loader threw an exception and a previous value is available.
   * Returns a point in time determining how long the exceptions should be suppressed, or
   * in other words, until when the previous loaded value should be returned by the cache.
   *
   * <p>The returned value is a point in time. If the currently cached
   * content is expired, returning a future time will effectively extend the entry
   * expiry.
   *
   * <p>If {@link Cache2kBuilder#expireAfterWrite(long, TimeUnit)} is specified, the
   * maximum duration will be capped with the specified value.
   *
   * <p>Returning 0 or a time in the past means the exception should not be suppressed.
   * The cache will call immediately {@link #retryLoadAfter} to determine how long the
   * exception should stay in the cache and when the next retry attempt takes place.
   *
   * <p>If the exception is not suppressed, it will be wrapped into a {@link CacheLoaderException}
   * and propagated to the cache client. This is customizable by the {@link ExceptionPropagator}.
   *
   * @param cachedEntry The entry representing the currently cached content.
   *                    It is possible that this data is already expired.
   *                    This entry never contains an exception.
   * @return Time in the future when the content should expire again. A zero or
   *         a time before the current time means the exception will not be suppressed. A
   *         {@link ExpiryPolicy#ETERNAL} means the exception will be
   *         suppressed and the recent content will be returned eternally.
   *         If the returned time is after {@link LoadExceptionInfo#getLoadTime()}
   *         the exception will be suppressed for the ongoing operation.
   */
  long suppressExceptionUntil(K key,
                              LoadExceptionInfo<K, V> loadExceptionInfo,
                              CacheEntry<K, V> cachedEntry);

  /**
   * Called after the loader threw an exception and no previous value is available or
   * {@link #suppressExceptionUntil} returned zero. Returns a point in time until then
   * an exception will be cached.
   *
   *  <p>If {@link Cache2kBuilder#expireAfterWrite(long, TimeUnit)} is specified, the
   *  maximum duration will be capped with the specified value.
   *
   * @return Time in the future when the exception should expire. A zero or
   *         a time before the current time means the exception will not be cached and
   *         a new load is triggered by the next {@code get()}. A {@link ExpiryPolicy#ETERNAL}
   *         means the exception will be  cached forever.
   */
  long retryLoadAfter(K key, LoadExceptionInfo<K, V> loadExceptionInfo);

}
