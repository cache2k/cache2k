// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheEntry;
import org.cache2k.api.LongCache;
import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.function.LongFunction;

/**
 * Wired cache for {@code long} keys. {@code get} and {@code peek} look up the entry in the
 * heap without boxing the key, the other {@code long} operations box the key, since the
 * entry action needs a key object.
 */
class LongWiredCache<V> extends WiredCache<Long, V> implements LongCache<V> {

  private Entry<Long, V> lookupQuick(long key) {
    return heapCache.lookupEntry(null, HeapCache.spreadHash(Long.hashCode(key)), key);
  }

  @Override
  public @Nullable V get(long key) {
    Entry<Long, V> e = lookupQuick(key);
    Object v = quickFreshValueOrWrapper(e);
    if (v != null) {
      return returnValue(v);
    }
    return getAfterQuickMiss(key, e);
  }

  @Override
  public @Nullable V peek(long key) {
    Object v = quickFreshValueOrWrapper(lookupQuick(key));
    if (v != null) {
      return returnValue(v);
    }
    return peekAfterQuickMiss(key);
  }

  @Override
  public @Nullable CacheEntry<Long, V> getEntry(long key) {
    return getEntry(Long.valueOf(key));
  }

  @Override
  public @Nullable CacheEntry<Long, V> peekEntry(long key) {
    return peekEntry(Long.valueOf(key));
  }

  @Override
  public boolean containsKey(long key) {
    return containsKey(Long.valueOf(key));
  }

  @Override
  public void put(long key, V value) {
    put(Long.valueOf(key), value);
  }

  @Override
  public V computeIfAbsent(long key, LongFunction<? extends V> function) {
    return computeIfAbsent(Long.valueOf(key), k -> function.apply(k));
  }

  @Override
  public boolean putIfAbsent(long key, V value) {
    return putIfAbsent(Long.valueOf(key), value);
  }

  @Override
  public @Nullable V peekAndReplace(long key, V value) {
    return peekAndReplace(Long.valueOf(key), value);
  }

  @Override
  public boolean replace(long key, V value) {
    return replace(Long.valueOf(key), value);
  }

  @Override
  public boolean replaceIfEquals(long key, V oldValue, V newValue) {
    return replaceIfEquals(Long.valueOf(key), oldValue, newValue);
  }

  @Override
  public @Nullable V peekAndRemove(long key) {
    return peekAndRemove(Long.valueOf(key));
  }

  @Override
  public boolean containsAndRemove(long key) {
    return containsAndRemove(Long.valueOf(key));
  }

  @Override
  public void remove(long key) {
    remove(Long.valueOf(key));
  }

  @Override
  public boolean removeIfEquals(long key, V expectedValue) {
    return removeIfEquals(Long.valueOf(key), expectedValue);
  }

  @Override
  public @Nullable V peekAndPut(long key, V value) {
    return peekAndPut(Long.valueOf(key), value);
  }

  @Override
  public void expireAt(long key, long time) {
    expireAt(Long.valueOf(key), time);
  }

  @Override
  public <@Nullable R> @Nullable R invoke(long key, EntryProcessor<Long, V, R> processor) {
    return invoke(Long.valueOf(key), processor);
  }

  @Override
  public void mutate(long key, EntryMutator<Long, V> mutator) {
    mutate(Long.valueOf(key), mutator);
  }

}
