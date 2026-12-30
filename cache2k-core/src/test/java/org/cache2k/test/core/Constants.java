// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.CacheEntry;
import org.cache2k.api.io.LoadExceptionInfo;
import org.cache2k.api.io.ResiliencePolicy;

/**
 * @author Jens Wilke
 */
public interface Constants {

  @SuppressWarnings("Convert2Diamond") // needs Java 9
  ResiliencePolicy<?, ?> RESILIENCE_CACHE_AND_SUPPRESS_EXCEPTIONS = new ResiliencePolicy<Object, Object>() {
    @Override
    public long suppressExceptionUntil(Object key, LoadExceptionInfo<Object, Object> loadExceptionInfo,
                                       CacheEntry<Object, Object> cachedEntry) {
      return ETERNAL;
    }

    @Override
    public long retryLoadAfter(Object key, LoadExceptionInfo<Object, Object> loadExceptionInfo) {
      return ETERNAL;
    }
  };
  @SuppressWarnings("unchecked")
  static <K, V> ResiliencePolicy<K, V> resilienceCacheAndSuppressExceptions() {
    return (ResiliencePolicy<K, V>) RESILIENCE_CACHE_AND_SUPPRESS_EXCEPTIONS;
  }

  @SuppressWarnings("Convert2Diamond") // needs Java 9
  ResiliencePolicy<?, ?> RESILIENCE_CACHE_EXCEPTIONS = new ResiliencePolicy<Object, Object>() {
    @Override
    public long suppressExceptionUntil(Object key, LoadExceptionInfo<Object, Object> loadExceptionInfo,
                                       CacheEntry<Object, Object> cachedEntry) {
      return NOW;
    }

    @Override
    public long retryLoadAfter(Object key, LoadExceptionInfo<Object, Object> loadExceptionInfo) {
      return ETERNAL;
    }
  };
  @SuppressWarnings("unchecked")
  static <K, V> ResiliencePolicy<K, V> resilienceCacheExceptions() {
    return (ResiliencePolicy<K, V>) RESILIENCE_CACHE_EXCEPTIONS;
  }

}
