// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.support;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheEntry;
import org.cache2k.api.event.CacheEntryCreatedListener;
import org.cache2k.api.io.LoadExceptionInfo;
import org.cache2k.api.io.ResiliencePolicy;

import java.time.Duration;

/**
 * @author Jens Wilke
 */
public interface SetupFragments {

  @SuppressWarnings("rawtypes")
  ResiliencePolicy RESILIENCE_CACHE_EXCEPTIONS = new ResiliencePolicy<Object, Object>() {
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

  /**
   * Cache exceptions forever or capped with {@link Cache2kBuilder#expireAfterWrite(Duration)}
   */
  default void resilienceCacheExceptions(Cache2kBuilder<?, ?> b) {
    b.resiliencePolicy(RESILIENCE_CACHE_EXCEPTIONS);
  }

  @SuppressWarnings("rawtypes")
  ResiliencePolicy RESILIENCE_CACHE_AND_SUPPRESS_EXCEPTIONS = new ResiliencePolicy<Object, Object>() {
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

  /**
   * Cache exceptions forever or capped with {@link Cache2kBuilder#expireAfterWrite(Duration)}
   */
  default void resilienceCacheAndSuppressExceptions(Cache2kBuilder<?, ?> b) {
    b.resiliencePolicy(RESILIENCE_CACHE_AND_SUPPRESS_EXCEPTIONS);
  }

  default void enableWiredCache(Cache2kBuilder<?, ?> b) {
    b.addListener((CacheEntryCreatedListener) (cache, entry) -> { });
  }

}
