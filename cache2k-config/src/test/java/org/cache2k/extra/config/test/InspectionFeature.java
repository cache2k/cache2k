// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.api.Cache;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.ToggleFeature;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Toggle feature for testing
 *
 * @author Jens Wilke
 */
public class InspectionFeature extends ToggleFeature {

  private static final Map<String, Map<String, Boolean>>
    MAP_MANAGER_CACHE_FLAG = new ConcurrentHashMap<>();

  public static boolean wasEnabled(Cache<?, ?> cache) {
    return
      MAP_MANAGER_CACHE_FLAG.getOrDefault(cache.getCacheManager().getName(), Collections.emptyMap())
        .getOrDefault(cache.getName(), false);
  }

  @Override
  protected <K, V> void doEnlist(CacheBuildContext<K, V> ctx) {
    MAP_MANAGER_CACHE_FLAG
      .computeIfAbsent(ctx.getCacheManager().getName(), s -> new ConcurrentHashMap<>())
      .put(ctx.getName(), true);
  }

}
