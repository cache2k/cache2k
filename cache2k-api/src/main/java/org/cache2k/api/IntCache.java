// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.function.IntFunction;

/**
 * The operations of {@link Cache} with a single key, with a {@code int} key, for a cache
 * with the key type {@code Integer}. The operations without a single key, e.g. bulk operations
 * and the life cycle, are in {@link AnyCache}. All operations are documented in {@link Cache}.
 *
 * <p><b>Limited benefits:</b> A cache with the key type {@code Integer} stores the {@code int}
 * key in its entries, without a key object, and operates on it internally anyhow, also when it
 * is used as {@code Cache<Integer, V>}. This interface only saves the boxing of the key at the
 * call. That matters when the JIT does not inline the call into the caller, e.g. deep in an
 * application: then a boxed key outside -128 to 127 is allocated on every call
 * (16 bytes), while the {@code int} call allocates nothing. With an inlined call the JIT
 * often removes the boxing anyway. Operations that hand out the key, e.g. to a loader, a
 * listener or an entry processor, use a boxed key in either case.
 *
 * <p>{@link Cache2kBuilder#buildForIntKey()} builds the cache with this interface.
 * {@code requestInterface(IntCache.class)} on a {@link Cache} with {@code Integer} keys returns
 * it, and {@code requestInterface(Cache.class)} on this interface the {@link Cache}. This
 * interface is no {@code Cache}, so a call with a {@code int} key always selects the
 * methods here, also with a value type like {@code Integer}.
 *
 * @param <V> type of the cache value
 * @author Jens Wilke
 * @see Cache
 * @since 3.0
 */
public interface IntCache<V> extends AnyCache<Integer, V> {

  /** Same as {@link Cache#get(Object)}, with a {@code int} key. */
  @Nullable V get(int key);

  /** Same as {@link Cache#getEntry(Object)}, with a {@code int} key. */
  @Nullable CacheEntry<Integer, V> getEntry(int key);

  /** Same as {@link Cache#peek(Object)}, with a {@code int} key. */
  @Nullable V peek(int key);

  /** Same as {@link Cache#peekEntry(Object)}, with a {@code int} key. */
  @Nullable CacheEntry<Integer, V> peekEntry(int key);

  /** Same as {@link Cache#containsKey(Object)}, with a {@code int} key. */
  boolean containsKey(int key);

  /** Same as {@link Cache#put(Object, Object)}, with a {@code int} key. */
  void put(int key, V value);

  /**
   * Same as {@link Cache#computeIfAbsent(Object, java.util.function.Function)}, with a
   * {@code int} key, which the function gets as well.
   */
  V computeIfAbsent(int key, IntFunction<? extends V> function);

  /** Same as {@link Cache#putIfAbsent(Object, Object)}, with a {@code int} key. */
  boolean putIfAbsent(int key, V value);

  /** Same as {@link Cache#peekAndReplace(Object, Object)}, with a {@code int} key. */
  @Nullable V peekAndReplace(int key, V value);

  /** Same as {@link Cache#replace(Object, Object)}, with a {@code int} key. */
  boolean replace(int key, V value);

  /** Same as {@link Cache#replaceIfEquals(Object, Object, Object)}, with a {@code int} key. */
  boolean replaceIfEquals(int key, V oldValue, V newValue);

  /** Same as {@link Cache#peekAndRemove(Object)}, with a {@code int} key. */
  @Nullable V peekAndRemove(int key);

  /** Same as {@link Cache#containsAndRemove(Object)}, with a {@code int} key. */
  boolean containsAndRemove(int key);

  /** Same as {@link Cache#remove(Object)}, with a {@code int} key. */
  void remove(int key);

  /** Same as {@link Cache#removeIfEquals(Object, Object)}, with a {@code int} key. */
  boolean removeIfEquals(int key, V expectedValue);

  /** Same as {@link Cache#peekAndPut(Object, Object)}, with a {@code int} key. */
  @Nullable V peekAndPut(int key, V value);

  /** Same as {@link Cache#expireAt(Object, long)}, with a {@code int} key. */
  void expireAt(int key, long time);

  /** Same as {@link Cache#invoke(Object, EntryProcessor)}, with a {@code int} key. */
  <@Nullable R> @Nullable R invoke(int key, EntryProcessor<Integer, V, R> processor);

  /** Same as {@link Cache#mutate(Object, EntryMutator)}, with a {@code int} key. */
  void mutate(int key, EntryMutator<Integer, V> mutator);

}
