// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.Cache;
import org.cache2k.CacheEntry;
import org.cache2k.event.CacheEntryRemovedListener;

/**
 * @author Jens Wilke
 */
public class BaseDummyListener<K, V> implements CacheEntryRemovedListener<K, V> {

  @Override
  public void onEntryRemoved(final Cache<K, V> cache, final CacheEntry<K, V> entry) {

  }

}
