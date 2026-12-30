// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.spring;

import org.cache2k.api.Cache;

import java.util.concurrent.Callable;

/**
 * Specialized cache wrapper in case a loader is configured. See {@link #get(Object, Callable)}
 *
 * @author Jens Wilke
 */
class SpringLoadingCache2kCache extends SpringCache2kCache {

  SpringLoadingCache2kCache(Cache<Object, Object> cache, boolean allowNullValues) {
    super(cache, allowNullValues);
  }

  /**
   * <p>Ignore the {@code valueLoader} parameter in case a loader is present. This makes
   * sure the loader is consistently used, and we make use of the cache2k features
   * refresh ahead and resilience. Does not wrap into
   * {@link org.springframework.cache.Cache.ValueRetrievalException}
   * intentionally, since this is only needed if the callable is used.
   */
  @SuppressWarnings("unchecked")
  @Override
  public <T> T get(Object key, Callable<T> valueLoader) {
    return (T) fromStoreValue(cache.get(key));
  }

  public boolean isLoaderPresent() {
    return true;
  }

}
