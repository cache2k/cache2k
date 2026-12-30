// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessingResult;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentMap;

/**
 * The operations of a cache that do not take a single key: bulk operations, views and the
 * life cycle. It is the common part of {@link Cache}, {@link IntCache} and {@link LongCache},
 * which add the operations with a single key, with a key object or a primitive key.
 *
 * <p>What a cache is and does is described in {@link Cache}, which declares and documents all
 * its methods, these as well. Use {@link Cache} in applications; this interface exists, so the
 * specialized interfaces do not inherit the single key operations with a key object.
 *
 * @param <K> type of the key
 * @param <V> type of the stored values
 * @author Jens Wilke
 * @see Cache
 * @since 3.0
 */
public interface AnyCache<K, V> extends DataAware<K, V>, AutoCloseable {

  /** See {@link Cache#getName()}. */
  String getName();

  /** See {@link Cache#removeAll(Iterable)}. */
  void removeAll(Iterable<? extends K> keys);

  /** See {@link Cache#loadAll(Iterable)}. */
  CompletableFuture<Void> loadAll(Iterable<? extends K> keys);

  /** See {@link Cache#reloadAll(Iterable)}. */
  CompletableFuture<Void> reloadAll(Iterable<? extends K> keys);

  /** See {@link Cache#invokeAll(Iterable, EntryProcessor)}. */
  <@Nullable R> Map<K, EntryProcessingResult<R>> invokeAll(
    Iterable<? extends K> keys, EntryProcessor<K, V, R> entryProcessor);

  /** See {@link Cache#mutateAll(Iterable, EntryMutator)}. */
  void mutateAll(Iterable<? extends K> keys, EntryMutator<K, V> mutator);

  /** See {@link Cache#getAll(Iterable)}. */
  Map<K, V> getAll(Iterable<? extends K> keys);

  /** See {@link Cache#peekAll(Iterable)}. */
  Map<K, V> peekAll(Iterable<? extends K> keys);

  /** See {@link Cache#putAll(Map)}. */
  void putAll(Map<? extends K, ? extends V> valueMap);

  /** See {@link Cache#keys()}. */
  Set<K> keys();

  /** See {@link Cache#entries()}. */
  Set<CacheEntry<K, V>> entries();

  /** See {@link Cache#removeAll()}. */
  void removeAll();

  /** See {@link Cache#clear()}. */
  void clear();

  /** See {@link Cache#close()}. */
  @Override
  void close();

  /** See {@link Cache#getCacheManager()}. */
  CacheManager getCacheManager();

  /** See {@link Cache#isClosed()}. */
  boolean isClosed();

  /** See {@link Cache#toString()}. */
  @Override
  String toString();

  /** See {@link Cache#requestInterface(Class)}. */
  <T> T requestInterface(Class<T> type);

  /** See {@link Cache#asMap()}. */
  ConcurrentMap<K, V> asMap();

}
