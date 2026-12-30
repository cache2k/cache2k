// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheEntry;
import org.cache2k.api.IntCache;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.function.IntFunction;

/**
 * Heap cache for {@code int} keys. The key is stored directly in the
 * {@code Entry.hashCode} field, see {@link IntKeyEntry}, there is no key object. The
 * {@code int} operations of {@link IntCache} need no boxing of the key, except the ones
 * that hand out the key, e.g. to the loader.
 *
 * @author Jens Wilke
 */
public class IntHeapCache<V> extends HeapCache<Integer, V> implements IntCache<V> {

  public IntHeapCache(InternalCacheBuildContext<Integer, V> ctx) {
    super(ctx, false);
  }

  protected static int hash(int key) {
    return spreadHash(Integer.hashCode(key));
  }

  @Override
  public Entry<Integer, V> newEntry(Integer key, long val) {
    return new IntKeyEntry<>((int) val);
  }

  @Override
  public int spreadHashFromEntry(Entry e) {
    return hash((int) e.hashCode);
  }

  @Override
  public Integer keyObjFromEntry(Entry<Integer, V> e) {
    return (int) e.hashCode;
  }

  /**
   * Modified hash table implementation. Rehash needs to calculate the correct hash code again.
   */
  @Override
  public HashTable<Integer, V> createHashTable() {
    return new StampedHash<Integer, V>(this) {
      @Override
      public int spreadHashFromEntry(long hc) {
        return hash((int) hc);
      }
    };
  }

  @Override
  public @Nullable V get(int key) {
    return getInternal(null, hash(key), key);
  }

  @Override
  public @Nullable CacheEntry<Integer, V> getEntry(int key) {
    return returnEntry(getEntryInternal(null, hash(key), key));
  }

  @Override
  public @Nullable V peek(int key) {
    return peekInternal(null, hash(key), key);
  }

  @Override
  public @Nullable CacheEntry<Integer, V> peekEntry(int key) {
    return returnEntry(peekEntryInternal(null, hash(key), key));
  }

  @Override
  public boolean containsKey(int key) {
    return containsKeyInternal(null, hash(key), key);
  }

  @Override
  public void put(int key, V value) {
    putInternal(null, hash(key), key, value);
  }

  @Override
  public V computeIfAbsent(int key, IntFunction<? extends V> function) {
    return computeIfAbsentInternal(null, hash(key), key, k -> function.apply(k));
  }

  @Override
  public boolean putIfAbsent(int key, V value) {
    return putIfAbsentInternal(null, hash(key), key, value);
  }

  @Override
  public @Nullable V peekAndReplace(int key, V value) {
    return peekAndReplaceInternal(null, hash(key), key, value);
  }

  @Override
  public boolean replace(int key, V value) {
    return replaceInternal(null, hash(key), key, false, null, value);
  }

  @Override
  public boolean replaceIfEquals(int key, V oldValue, V newValue) {
    return replaceInternal(null, hash(key), key, true, oldValue, newValue);
  }

  @Override
  public @Nullable V peekAndRemove(int key) {
    return peekAndRemoveInternal(null, hash(key), key);
  }

  @Override
  public boolean containsAndRemove(int key) {
    return containsAndRemoveInternal(null, hash(key), key);
  }

  @Override
  public void remove(int key) {
    containsAndRemoveInternal(null, hash(key), key);
  }

  @Override
  public boolean removeIfEquals(int key, V expectedValue) {
    return removeIfEqualsInternal(null, hash(key), key, expectedValue);
  }

  @Override
  public @Nullable V peekAndPut(int key, V value) {
    return peekAndPutInternal(null, hash(key), key, value);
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
