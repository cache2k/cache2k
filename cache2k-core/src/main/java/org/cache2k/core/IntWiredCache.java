// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheEntry;
import org.cache2k.api.IntCache;
import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.function.IntFunction;

/**
 * Wired cache for {@code int} keys. {@code get} and {@code peek} look up the entry in the
 * heap without boxing the key, the other {@code int} operations box the key, since the
 * entry action needs a key object.
 */
class IntWiredCache<V> extends WiredCache<Integer, V> implements IntCache<V> {

  private Entry<Integer, V> lookupQuick(int key) {
    return heapCache.lookupEntry(null, HeapCache.spreadHash(Integer.hashCode(key)), key);
  }

  @Override
  public @Nullable V get(int key) {
    Entry<Integer, V> e = lookupQuick(key);
    Object v = quickFreshValueOrWrapper(e);
    if (v != null) {
      return returnValue(v);
    }
    return getAfterQuickMiss(key, e);
  }

  @Override
  public @Nullable V peek(int key) {
    Object v = quickFreshValueOrWrapper(lookupQuick(key));
    if (v != null) {
      return returnValue(v);
    }
    return peekAfterQuickMiss(key);
  }

  @Override
  public @Nullable CacheEntry<Integer, V> getEntry(int key) {
    return getEntry(Integer.valueOf(key));
  }

  @Override
  public @Nullable CacheEntry<Integer, V> peekEntry(int key) {
    return peekEntry(Integer.valueOf(key));
  }

  @Override
  public boolean containsKey(int key) {
    return containsKey(Integer.valueOf(key));
  }

  @Override
  public void put(int key, V value) {
    put(Integer.valueOf(key), value);
  }

  @Override
  public V computeIfAbsent(int key, IntFunction<? extends V> function) {
    return computeIfAbsent(Integer.valueOf(key), k -> function.apply(k));
  }

  @Override
  public boolean putIfAbsent(int key, V value) {
    return putIfAbsent(Integer.valueOf(key), value);
  }

  @Override
  public @Nullable V peekAndReplace(int key, V value) {
    return peekAndReplace(Integer.valueOf(key), value);
  }

  @Override
  public boolean replace(int key, V value) {
    return replace(Integer.valueOf(key), value);
  }

  @Override
  public boolean replaceIfEquals(int key, V oldValue, V newValue) {
    return replaceIfEquals(Integer.valueOf(key), oldValue, newValue);
  }

  @Override
  public @Nullable V peekAndRemove(int key) {
    return peekAndRemove(Integer.valueOf(key));
  }

  @Override
  public boolean containsAndRemove(int key) {
    return containsAndRemove(Integer.valueOf(key));
  }

  @Override
  public void remove(int key) {
    remove(Integer.valueOf(key));
  }

  @Override
  public boolean removeIfEquals(int key, V expectedValue) {
    return removeIfEquals(Integer.valueOf(key), expectedValue);
  }

  @Override
  public @Nullable V peekAndPut(int key, V value) {
    return peekAndPut(Integer.valueOf(key), value);
  }

  @Override
  public void expireAt(int key, long time) {
    expireAt(Integer.valueOf(key), time);
  }

  @Override
  public <@Nullable R> @Nullable R invoke(int key, EntryProcessor<Integer, V, R> processor) {
    return invoke(Integer.valueOf(key), processor);
  }

  @Override
  public void mutate(int key, EntryMutator<Integer, V> mutator) {
    mutate(Integer.valueOf(key), mutator);
  }

}
