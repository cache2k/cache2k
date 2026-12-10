package org.cache2k.extra.spring;

/*-
 * #%L
 * cache2k Spring framework support
 * %%
 * Copyright (C) 2000 - 2022 headissue GmbH, Munich
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import org.jspecify.annotations.Nullable;
import org.springframework.cache.support.AbstractValueAdaptingCache;
import org.springframework.util.Assert;

import java.util.concurrent.Callable;

/**
 * Cache wrapper for the spring cache abstraction.
 *
 * <p>cache2k does not store {@code null} values. If {@code null} values are allowed,
 * which is the Spring default, a {@code null} is stored in cache2k as
 * {@link org.springframework.cache.support.NullValue#INSTANCE}, like other Spring cache
 * implementations do.
 *
 * @author Jens Wilke
 */
public class SpringCache2kCache extends AbstractValueAdaptingCache {

  protected final org.cache2k.Cache<Object, Object> cache;

  /**
   * Create an adapter instance for the given cache2k instance, allowing {@code null} values.
   *
   * @param cache the cache2k cache instance to adapt
   */
  public SpringCache2kCache(org.cache2k.Cache<Object, Object> cache) {
    this(cache, true);
  }

  /**
   * Create an adapter instance for the given cache2k instance.
   *
   * @param cache the cache2k cache instance to adapt
   * @param allowNullValues whether to accept and store {@code null} values for this cache
   */
  public SpringCache2kCache(org.cache2k.Cache<Object, Object> cache, boolean allowNullValues) {
    super(allowNullValues);
    Assert.notNull(cache, "Cache must not be null");
    this.cache = cache;
  }

  @Override
  public String getName() {
    return cache.getName();
  }

  @Override
  public org.cache2k.Cache<Object, Object> getNativeCache() {
    return cache;
  }

  /**
   * Get the stored value from the cache, may invoke the loader if one is specified.
   * Used by {@link #get(Object)}, which Spring calls if the sync parameter is not set,
   * and by {@link #get(Object, Class)}.
   */
  @Override
  protected @Nullable Object lookup(Object key) {
    return cache.get(key);
  }

  /**
   * This method is called instead of {@link #get} and {@link #put} in case {@code sync=true} is
   * specified on the {@code Cacheable} annotation.
   */
  @SuppressWarnings("unchecked")
  @Override
  public <T> T get(Object key, Callable<T> valueLoader) {
    try {
      return (T) fromStoreValue(cache.computeIfAbsent(key, k -> {
        try {
          return toStoreValue(valueLoader.call());
        } catch (Throwable ex) {
          throw new WrappedException(ex);
        }}));
    } catch (WrappedException ex) {
      throw new ValueRetrievalException(key, valueLoader, ex.getCause());
    }
  }

  private static class WrappedException extends RuntimeException {
    public WrappedException(Throwable cause) {
      super(cause);
    }
  }

  @Override
  public void put(Object key, @Nullable Object value) {
    cache.put(key, toStoreValue(value));
  }

  @Override
  public @Nullable ValueWrapper putIfAbsent(Object key, @Nullable Object value) {
    Object storeValue = toStoreValue(value);
    return cache.invoke(key, e -> {
      if (e.exists()) {
        return toValueWrapper(e.getValue());
      }
      e.setValue(storeValue);
      return null;
    });
  }

  /**
   * May work async.
   */
  @Override
  public void evict(Object key) {
    cache.remove(key);
  }

  /**
   * May work async.
   */
  @Override
  public void clear() {
    cache.clear();
  }

  /**
   * Returns when evicted.
   */
  @Override
  public boolean evictIfPresent(Object key) {
    return cache.containsAndRemove(key);
  }

  /**
   * Like clear, but returns when everything is cleared.
   */
  @Override
  public boolean invalidate() {
    boolean notEmpty = !cache.asMap().isEmpty();
    cache.clear();
    return notEmpty;
  }

  public boolean isLoaderPresent() {
    return false;
  }

}
