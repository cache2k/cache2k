// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.io;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * Extension to the cache load with bulk load capabilities. The async variant
 * {@link AsyncBulkCacheLoader} provides the detailed context information.
 *
 * <p>See {@link AsyncBulkCacheLoader} for more details on bulk processing.
 * The {@link AsyncBulkCacheLoader} interface should be preferred.
 *
 * @author Jens Wilke
 * @since 2.2
 * @see CacheLoader
 * @see AsyncBulkCacheLoader
 */
@FunctionalInterface
public interface BulkCacheLoader<K, V> extends CacheLoader<K, V> {

  /**
   * Load all data referenced by the key set. This operation to load more efficiently
   * in case the cache client uses {@link org.cache2k.api.Cache#loadAll(Iterable)} or
   * {@link org.cache2k.api.Cache#getAll(Iterable)}.
   *
   * @param keys keys to load
   * @return a map containing values for all keys that were requested
   */
  Map<K, V> loadAll(Set<? extends K> keys) throws Exception;

  /**
   * By default uses {@link #loadAll} to load a singe value.
   * If the key is missing in the result, {@code null} is returned and the cache
   * handles it like a loaded {@code null} value.
   */
  @SuppressWarnings("NullAway")
  @Override
  default V load(K key) throws Exception {
    return loadAll(Collections.singleton(key)).get(key);
  }

}
