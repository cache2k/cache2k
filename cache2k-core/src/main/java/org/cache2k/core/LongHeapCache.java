// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheEntry;
import org.cache2k.api.LongCache;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.function.LongFunction;

/**
 * Heap cache for {@code long} keys. The key is stored directly in the
 * {@code Entry.hashCode} field, see {@link LongKeyEntry}, there is no key object. The
 * {@code long} operations of {@link LongCache} need no boxing of the key, except the ones
 * that hand out the key, e.g. to the loader.
 *
 * @author Jens Wilke
 */
public class LongHeapCache<V> extends HeapCache<Long, V> implements LongCache<V> {

  public LongHeapCache(InternalCacheBuildContext<Long, V> ctx) {
    super(ctx, false);
  }

  protected static int hash(long key) {
    return spreadHash(Long.hashCode(key));
  }

  @Override
  public Entry<Long, V> newEntry(Long key, long val) {
    return new LongKeyEntry<>(val);
  }

  @Override
  public int spreadHashFromEntry(Entry e) {
    return hash(e.hashCode);
  }

  @Override
  public Long keyObjFromEntry(Entry<Long, V> e) {
    return e.hashCode;
  }

  /**
   * Modified hash table implementation. Rehash needs to calculate the correct hash code again.
   */
  @Override
  public HashTable<Long, V> createHashTable() {
    return new StampedHash<Long, V>(this) {
      @Override
      public int spreadHashFromEntry(long hc) {
        return hash(hc);
      }
    };
  }

  @Override
  public @Nullable V get(long key) {
    return getInternal(null, hash(key), key);
  }

  @Override
  public @Nullable CacheEntry<Long, V> getEntry(long key) {
    return returnEntry(getEntryInternal(null, hash(key), key));
  }

  @Override
  public @Nullable V peek(long key) {
    return peekInternal(null, hash(key), key);
  }

  @Override
  public @Nullable CacheEntry<Long, V> peekEntry(long key) {
    return returnEntry(peekEntryInternal(null, hash(key), key));
  }

  @Override
  public boolean containsKey(long key) {
    return containsKeyInternal(null, hash(key), key);
  }

  @Override
  public void put(long key, V value) {
    putInternal(null, hash(key), key, value);
  }

  @Override
  public V computeIfAbsent(long key, LongFunction<? extends V> function) {
    return computeIfAbsentInternal(null, hash(key), key, k -> function.apply(k));
  }

  @Override
  public boolean putIfAbsent(long key, V value) {
    return putIfAbsentInternal(null, hash(key), key, value);
  }

  @Override
  public @Nullable V peekAndReplace(long key, V value) {
    return peekAndReplaceInternal(null, hash(key), key, value);
  }

  @Override
  public boolean replace(long key, V value) {
    return replaceInternal(null, hash(key), key, false, null, value);
  }

  @Override
  public boolean replaceIfEquals(long key, V oldValue, V newValue) {
    return replaceInternal(null, hash(key), key, true, oldValue, newValue);
  }

  @Override
  public @Nullable V peekAndRemove(long key) {
    return peekAndRemoveInternal(null, hash(key), key);
  }

  @Override
  public boolean containsAndRemove(long key) {
    return containsAndRemoveInternal(null, hash(key), key);
  }

  @Override
  public void remove(long key) {
    containsAndRemoveInternal(null, hash(key), key);
  }

  @Override
  public boolean removeIfEquals(long key, V expectedValue) {
    return removeIfEqualsInternal(null, hash(key), key, expectedValue);
  }

  @Override
  public @Nullable V peekAndPut(long key, V value) {
    return peekAndPutInternal(null, hash(key), key, value);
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
