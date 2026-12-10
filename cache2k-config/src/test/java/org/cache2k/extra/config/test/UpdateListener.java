// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.Cache;
import org.cache2k.CacheEntry;
import org.cache2k.event.CacheEntryUpdatedListener;

/**
 * @author Jens Wilke
 */
public class UpdateListener implements CacheEntryUpdatedListener<Object, Object> {

  @Override
  public void onEntryUpdated(Cache<Object, Object> cache,
                             CacheEntry<Object, Object> currentEntry,
                             CacheEntry<Object, Object> newEntry) {
  }

}
