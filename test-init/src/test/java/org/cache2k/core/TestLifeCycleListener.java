// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheManager;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.core.internal.InternalCacheCloseContext;
import org.cache2k.core.spi.CacheLifeCycleListener;
import org.cache2k.core.spi.CacheManagerLifeCycleListener;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Life cycle listener registered as service for the tests of this module, see
 * {@code META-INF/services} in the test resources. It sees every manager and cache of
 * the module tests, records only the events of managers whose name starts with
 * {@link #PREFIX}, and fails on close for names that contain {@link #FAIL}.
 *
 * @see LifeCycleListenerTest
 */
public class TestLifeCycleListener implements CacheLifeCycleListener, CacheManagerLifeCycleListener {

  static final String PREFIX = "lifeCycleTest";
  static final String FAIL = "-failing";
  static final List<String> EVENTS = new CopyOnWriteArrayList<>();

  private static boolean recorded(CacheManager m) {
    return m.getName().startsWith(PREFIX);
  }

  private static void record(CacheManager m, String event) {
    if (recorded(m)) {
      EVENTS.add(m.getName() + ": " + event);
    }
  }

  @Override
  public <K, V> void cacheCreated(Cache<K, V> cache, InternalCacheBuildContext<K, V> ctx) {
    record(cache.getCacheManager(), "cacheCreated " + cache.getName());
  }

  @Override
  public <K, V> void cacheClosed(Cache<K, V> cache, InternalCacheCloseContext ctx) {
    record(cache.getCacheManager(), "cacheClosed " + cache.getName());
    if (recorded(cache.getCacheManager()) && cache.getName().contains(FAIL)) {
      throw new IllegalStateException("cacheClosed " + cache.getName());
    }
  }

  @Override
  public void managerCreated(CacheManager m) {
    record(m, "managerCreated");
  }

  @Override
  public void managerDestroyed(CacheManager m) {
    record(m, "managerDestroyed");
    if (recorded(m) && m.getName().contains(FAIL)) {
      throw new IllegalStateException("managerDestroyed " + m.getName());
    }
  }

}
