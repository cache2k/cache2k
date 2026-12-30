// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.event;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheEntry;

/**
 * Fires in case a cache entry is mutated. This happens on {@link Cache#put} and its variants
 * if a previous entry exists, or if a value is reloaded or refreshed after expiry.
 *
 * @author Jens Wilke
 */
public interface CacheEntryUpdatedListener<K, V> extends CacheEntryOperationListener<K, V> {

  /**
   * Called after a mutation of a cache entry and after all cache writers ran successfully.
   *
   * <p>Exceptions thrown by asynchronous listeners will be propagated to the cache client
   * directly.
   *
   * @param cache Reference to the cache that generated the event.
   * @param currentEntry Entry containing the current data. It is only valid to access the object
   *                     during the call of this method. The object value may become invalid
   *                     afterwards.
   * @param newEntry entry containing the data after the update operation was applied.
   *                         The data will be visible after all synchronous events are processed.
   *                         It is only valid to access the object during the
   *                     call of this method. The object value may become invalid afterwards.
   */
  void onEntryUpdated(
    Cache<K, V> cache, CacheEntry<K, V> currentEntry, CacheEntry<K, V> newEntry) throws Exception;

}
