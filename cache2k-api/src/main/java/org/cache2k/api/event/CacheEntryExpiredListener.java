// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.event;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheEntry;

/**
 * Listener called when an entry expires.
 *
 * <p>The listener is called after an entry logically expired.
 * In case a load is triggered by the expiry an expiry event is sent before the load
 * is started.
 *
 * @author Jens Wilke
 */
public interface CacheEntryExpiredListener<K, V> extends CacheEntryOperationListener<K, V> {

  /**
   * Called after the expiry of an entry.
   *
   * @param cache Reference to the cache that generated the event.
   * @param entry Entry containing the last data. It is only valid to access the object during the
   *              call of this method. The object value may become invalid afterwards.
   */
  void onEntryExpired(Cache<K, V> cache, CacheEntry<K, V> entry) throws Exception;

}
