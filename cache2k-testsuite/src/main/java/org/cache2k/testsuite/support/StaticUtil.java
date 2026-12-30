// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.support;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.event.CacheEntryRemovedListener;

/**
 * @author Jens Wilke
 */
public class StaticUtil {

  /**
   * Enforce the usage of wired cache by registering a dummy listener.
   */
  public static <K, V> Cache2kBuilder<K, V> enforceWiredCache(Cache2kBuilder<K, V> b) {
    return b.addListener((CacheEntryRemovedListener<K, V>) (cache, entry) -> { });
  }

  public static int count(Iterable<?> iterable) {
    int count = 0;
    for (Object ignored : iterable) {
      count++;
    }
    return count;
  }

}
