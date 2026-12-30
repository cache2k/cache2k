// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.event;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheEntry;

/**
 * Called when an entry gets evicted by the cache. Eviction means removal from the cache due
 * to capacity constrains. For removal because of expiry a separate event is sent.
 *
 * @author Jens Wilke
 */
public interface CacheEntryEvictedListener<K, V> extends CacheEntryOperationListener<K, V> {

  /**
   * Called upon eviction of a cache entry. When used as synchronous listener other cache
   * operations can still proceed except for this entry or {@link Cache#removeAll()}.
   *
   * @param cache The cache that generated the event
   * @param entry Entry containing the recent data
   */
  void onEntryEvicted(Cache<K, V> cache, CacheEntry<K, V> entry) throws Exception;

}
