// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.event.CacheEntryRemovedListener;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.CacheManager.getInstance;

/**
 * @author Jens Wilke
 */
public class StaticUtil {

  public static InternalCacheInfo latestInfo(Cache c) {
    return ((InternalCache) c).getConsistentInfo();
  }

  /**
   * Enforce the usage of wired cache by registering a dummy listener.
   */
  @SuppressWarnings("unchecked")
  public static <K, V> Cache2kBuilder<K, V> enforceWiredCache(Cache2kBuilder<K, V> b) {
    return b.addListener((CacheEntryRemovedListener<K, V>) (cache, entry) -> {
    });
  }

  public static void allCachesClosed() {
    assertThat(getInstance().getActiveCaches().iterator().hasNext())
      .as("all caches closed")
      .isFalse();
  }

  public static int count(Iterable<?> things) {
    int count = 0;
    for (Object o : things) {
      count++;
    }
    return count;
  }

}
