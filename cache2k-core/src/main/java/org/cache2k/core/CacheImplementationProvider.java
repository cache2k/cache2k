// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.eviction.HeapCacheForEviction;
import org.cache2k.core.eviction.InternalEvictionListener;

/**
 * Creates the heap cache and its eviction, so another implementation can replace them, e.g.
 * an experimental one. Resolved once via the service loader, the first one found is used,
 * {@link DefaultCacheImplementationProvider} if there is none. The heap cache creates its
 * hash table ({@link HeapCache#createHashTable()}) and its entries
 * ({@link HeapCache#newEntry(Object, long)}).
 *
 * @author Jens Wilke
 */
public interface CacheImplementationProvider {

  /**
   * The heap cache for the key type of the configuration, specialised for {@code Integer}
   * and {@code Long} keys.
   */
  <K, V> HeapCache<K, V> createHeapCache(InternalCacheBuildContext<K, V> ctx);

  /**
   * The eviction of the heap cache, see
   * {@link org.cache2k.core.eviction.EvictionFactory#constructEviction}.
   */
  Eviction createEviction(InternalCacheBuildContext<?, ?> ctx, HeapCacheForEviction<?, ?> hc,
                          InternalEvictionListener<?, ?> listener, Cache2kConfig<?, ?> config,
                          int availableProcessors);

}
