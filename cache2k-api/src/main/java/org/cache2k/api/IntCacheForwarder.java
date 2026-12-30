// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.function.IntFunction;

/**
 * Provides the {@link IntCache} interface for a cache with {@code Integer} keys, if a cache
 * wrapper returns a cache that does not implement it, see
 * {@link Cache2kBuilder#buildForIntKey()}. The {@code int} operations box the key and call
 * the cache.
 */
final class IntCacheForwarder<V> extends ForwardingCache<Integer, V> implements IntCache<V> {

  private final Cache<Integer, V> delegate;

  IntCacheForwarder(Cache<Integer, V> delegate) {
    this.delegate = delegate;
  }

  @Override
  protected Cache<Integer, V> delegate() {
    return delegate;
  }

  /**
   * This forwarder for an interface it implements, e.g. {@link IntCache} or {@link Cache},
   * otherwise the cache.
   */
  @Override
  public <X> X requestInterface(Class<X> type) {
    if (type.isInstance(this)) {
      return type.cast(this);
    }
    return delegate.requestInterface(type);
  }

  @Override
  public @Nullable V get(int key) {
    return delegate.get(Integer.valueOf(key));
  }

  @Override
  public @Nullable CacheEntry<Integer, V> getEntry(int key) {
    return delegate.getEntry(Integer.valueOf(key));
  }

  @Override
  public @Nullable V peek(int key) {
    return delegate.peek(Integer.valueOf(key));
  }

  @Override
  public @Nullable CacheEntry<Integer, V> peekEntry(int key) {
    return delegate.peekEntry(Integer.valueOf(key));
  }

  @Override
  public boolean containsKey(int key) {
    return delegate.containsKey(Integer.valueOf(key));
  }

  @Override
  public void put(int key, V value) {
    delegate.put(Integer.valueOf(key), value);
  }

  @Override
  public V computeIfAbsent(int key, IntFunction<? extends V> function) {
    return delegate.computeIfAbsent(Integer.valueOf(key), k -> function.apply(k));
  }

  @Override
  public boolean putIfAbsent(int key, V value) {
    return delegate.putIfAbsent(Integer.valueOf(key), value);
  }

  @Override
  public @Nullable V peekAndReplace(int key, V value) {
    return delegate.peekAndReplace(Integer.valueOf(key), value);
  }

  @Override
  public boolean replace(int key, V value) {
    return delegate.replace(Integer.valueOf(key), value);
  }

  @Override
  public boolean replaceIfEquals(int key, V oldValue, V newValue) {
    return delegate.replaceIfEquals(Integer.valueOf(key), oldValue, newValue);
  }

  @Override
  public @Nullable V peekAndRemove(int key) {
    return delegate.peekAndRemove(Integer.valueOf(key));
  }

  @Override
  public boolean containsAndRemove(int key) {
    return delegate.containsAndRemove(Integer.valueOf(key));
  }

  @Override
  public void remove(int key) {
    delegate.remove(Integer.valueOf(key));
  }

  @Override
  public boolean removeIfEquals(int key, V expectedValue) {
    return delegate.removeIfEquals(Integer.valueOf(key), expectedValue);
  }

  @Override
  public @Nullable V peekAndPut(int key, V value) {
    return delegate.peekAndPut(Integer.valueOf(key), value);
  }

  @Override
  public void expireAt(int key, long time) {
    delegate.expireAt(Integer.valueOf(key), time);
  }

  @Override
  public <@Nullable R> @Nullable R invoke(int key, EntryProcessor<Integer, V, R> processor) {
    return delegate.invoke(Integer.valueOf(key), processor);
  }

  @Override
  public void mutate(int key, EntryMutator<Integer, V> mutator) {
    delegate.mutate(Integer.valueOf(key), mutator);
  }

}
