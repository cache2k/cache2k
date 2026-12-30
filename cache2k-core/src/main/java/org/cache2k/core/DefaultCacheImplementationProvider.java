// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.eviction.EvictionFactory;
import org.cache2k.core.eviction.HeapCacheForEviction;
import org.cache2k.core.eviction.InternalEvictionListener;

/**
 * The heap cache and the eviction of cache2k-core.
 *
 * @author Jens Wilke
 */
public class DefaultCacheImplementationProvider implements CacheImplementationProvider {

  private static final EvictionFactory EVICTION_FACTORY = new EvictionFactory();

  @SuppressWarnings("unchecked")
  @Override
  public <K, V> HeapCache<K, V> createHeapCache(InternalCacheBuildContext<K, V> ctx) {
    Class<?> keyType = ctx.getConfig().getKeyType().getType();
    if (keyType == Integer.class) {
      return (HeapCache<K, V>) new IntHeapCache<>((InternalCacheBuildContext<Integer, V>) ctx);
    } else if (keyType == Long.class) {
      return (HeapCache<K, V>) new LongHeapCache<>((InternalCacheBuildContext<Long, V>) ctx);
    }
    return new HeapCache<>(ctx);
  }

  @Override
  public Eviction createEviction(InternalCacheBuildContext<?, ?> ctx,
                                 HeapCacheForEviction<?, ?> hc,
                                 InternalEvictionListener<?, ?> listener,
                                 Cache2kConfig<?, ?> config, int availableProcessors) {
    return EVICTION_FACTORY.constructEviction(ctx, hc, listener, config, availableProcessors);
  }

}
