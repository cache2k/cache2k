// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.event;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheEntry;

/**
 * Called when an entry was actively removed from the cache. This is not called when an
 * entry was evicted or expired.
 *
 * @author Jens Wilke
 */
public interface CacheEntryRemovedListener<K, V> extends CacheEntryOperationListener<K, V> {

  /**
   * Called after the removal of a cache entry and after all cache writers ran successfully.
   *
   * <p>Exceptions thrown by asynchronous listeners will be propagated to the cache client
   * directly.
   *
   * @param cache The cache that generated the event.
   * @param entry Entry containing the last data. It is only valid to access the object during the
   *                     call of this method. The object value may become invalid afterwards.
   */
  void onEntryRemoved(Cache<K, V> cache, CacheEntry<K, V> entry) throws Exception;

}
