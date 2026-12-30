// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

import org.cache2k.api.Cache;

/**
 * Wraps a cache in order to add functionality like tracing.
 * The cache wrapper is called after a cache is build and may wrap
 * a cache instance. The {@link org.cache2k.api.Cache2kBuilder#build} and
 * {@link org.cache2k.api.CacheManager#getCache(String)} will return the wrapped
 * cache instead of the original. Depending on the configuration the wrapper
 * may also decide to just return the original cache instance.
 *
 * <p>The configuration allows specifying two different wrappers.
 * One for tracing {@link Cache2kConfig#setTraceCacheWrapper(CacheWrapper)} and
 * one for general use {@link Cache2kConfig#setCacheWrapper(CacheWrapper)}. The wrapping
 * is applied in that order, with tracing first.
 *
 * <p>To wrap a Cache the base classes {@link org.cache2k.api.AbstractCache}
 * or {@link org.cache2k.api.ForwardingCache} are available.
 *
 * @author Jens Wilke
 */
public interface CacheWrapper {

  <K, V> Cache<K, V> wrap(CacheBuildContext<K, V> context, Cache<K, V> cache);

}
