// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.function.LongFunction;

/**
 * The operations of {@link Cache} with a single key, with a {@code long} key, for a cache
 * with the key type {@code Long}. The operations without a single key, e.g. bulk operations
 * and the life cycle, are in {@link AnyCache}. All operations are documented in {@link Cache}.
 *
 * <p><b>Limited benefits:</b> A cache with the key type {@code Long} stores the {@code long}
 * key in its entries, without a key object, and operates on it internally anyhow, also when it
 * is used as {@code Cache<Long, V>}. This interface only saves the boxing of the key at the
 * call. That matters when the JIT does not inline the call into the caller, e.g. deep in an
 * application: then a boxed key outside -128 to 127 is allocated on every call
 * (24 bytes), while the {@code long} call allocates nothing. With an inlined call the JIT
 * often removes the boxing anyway. Operations that hand out the key, e.g. to a loader, a
 * listener or an entry processor, use a boxed key in either case.
 *
 * <p>{@link Cache2kBuilder#buildForLongKey()} builds the cache with this interface.
 * {@code requestInterface(LongCache.class)} on a {@link Cache} with {@code Long} keys returns
 * it, and {@code requestInterface(Cache.class)} on this interface the {@link Cache}. This
 * interface is no {@code Cache}, so a call with a {@code long} key always selects the
 * methods here, also with a value type like {@code Long}.
 *
 * @param <V> type of the cache value
 * @author Jens Wilke
 * @see Cache
 * @since 3.0
 */
public interface LongCache<V> extends AnyCache<Long, V> {

  /** Same as {@link Cache#get(Object)}, with a {@code long} key. */
  @Nullable V get(long key);

  /** Same as {@link Cache#getEntry(Object)}, with a {@code long} key. */
  @Nullable CacheEntry<Long, V> getEntry(long key);

  /** Same as {@link Cache#peek(Object)}, with a {@code long} key. */
  @Nullable V peek(long key);

  /** Same as {@link Cache#peekEntry(Object)}, with a {@code long} key. */
  @Nullable CacheEntry<Long, V> peekEntry(long key);

  /** Same as {@link Cache#containsKey(Object)}, with a {@code long} key. */
  boolean containsKey(long key);

  /** Same as {@link Cache#put(Object, Object)}, with a {@code long} key. */
  void put(long key, V value);

  /**
   * Same as {@link Cache#computeIfAbsent(Object, java.util.function.Function)}, with a
   * {@code long} key, which the function gets as well.
   */
  V computeIfAbsent(long key, LongFunction<? extends V> function);

  /** Same as {@link Cache#putIfAbsent(Object, Object)}, with a {@code long} key. */
  boolean putIfAbsent(long key, V value);

  /** Same as {@link Cache#peekAndReplace(Object, Object)}, with a {@code long} key. */
  @Nullable V peekAndReplace(long key, V value);

  /** Same as {@link Cache#replace(Object, Object)}, with a {@code long} key. */
  boolean replace(long key, V value);

  /** Same as {@link Cache#replaceIfEquals(Object, Object, Object)}, with a {@code long} key. */
  boolean replaceIfEquals(long key, V oldValue, V newValue);

  /** Same as {@link Cache#peekAndRemove(Object)}, with a {@code long} key. */
  @Nullable V peekAndRemove(long key);

  /** Same as {@link Cache#containsAndRemove(Object)}, with a {@code long} key. */
  boolean containsAndRemove(long key);

  /** Same as {@link Cache#remove(Object)}, with a {@code long} key. */
  void remove(long key);

  /** Same as {@link Cache#removeIfEquals(Object, Object)}, with a {@code long} key. */
  boolean removeIfEquals(long key, V expectedValue);

  /** Same as {@link Cache#peekAndPut(Object, Object)}, with a {@code long} key. */
  @Nullable V peekAndPut(long key, V value);

  /** Same as {@link Cache#expireAt(Object, long)}, with a {@code long} key. */
  void expireAt(long key, long time);

  /** Same as {@link Cache#invoke(Object, EntryProcessor)}, with a {@code long} key. */
  <@Nullable R> @Nullable R invoke(long key, EntryProcessor<Long, V, R> processor);

  /** Same as {@link Cache#mutate(Object, EntryMutator)}, with a {@code long} key. */
  void mutate(long key, EntryMutator<Long, V> mutator);

}
