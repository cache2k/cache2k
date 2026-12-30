// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

import org.cache2k.api.processor.EntryMutator;
import org.cache2k.api.processor.EntryProcessor;
import org.jspecify.annotations.Nullable;

import java.util.function.LongFunction;

/**
 * Provides the {@link LongCache} interface for a cache with {@code Long} keys, if a cache
 * wrapper returns a cache that does not implement it, see
 * {@link Cache2kBuilder#buildForLongKey()}. The {@code long} operations box the key and call
 * the cache.
 */
final class LongCacheForwarder<V> extends ForwardingCache<Long, V> implements LongCache<V> {

  private final Cache<Long, V> delegate;

  LongCacheForwarder(Cache<Long, V> delegate) {
    this.delegate = delegate;
  }

  @Override
  protected Cache<Long, V> delegate() {
    return delegate;
  }

  /**
   * This forwarder for an interface it implements, e.g. {@link LongCache} or {@link Cache},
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
  public @Nullable V get(long key) {
    return delegate.get(Long.valueOf(key));
  }

  @Override
  public @Nullable CacheEntry<Long, V> getEntry(long key) {
    return delegate.getEntry(Long.valueOf(key));
  }

  @Override
  public @Nullable V peek(long key) {
    return delegate.peek(Long.valueOf(key));
  }

  @Override
  public @Nullable CacheEntry<Long, V> peekEntry(long key) {
    return delegate.peekEntry(Long.valueOf(key));
  }

  @Override
  public boolean containsKey(long key) {
    return delegate.containsKey(Long.valueOf(key));
  }

  @Override
  public void put(long key, V value) {
    delegate.put(Long.valueOf(key), value);
  }

  @Override
  public V computeIfAbsent(long key, LongFunction<? extends V> function) {
    return delegate.computeIfAbsent(Long.valueOf(key), k -> function.apply(k));
  }

  @Override
  public boolean putIfAbsent(long key, V value) {
    return delegate.putIfAbsent(Long.valueOf(key), value);
  }

  @Override
  public @Nullable V peekAndReplace(long key, V value) {
    return delegate.peekAndReplace(Long.valueOf(key), value);
  }

  @Override
  public boolean replace(long key, V value) {
    return delegate.replace(Long.valueOf(key), value);
  }

  @Override
  public boolean replaceIfEquals(long key, V oldValue, V newValue) {
    return delegate.replaceIfEquals(Long.valueOf(key), oldValue, newValue);
  }

  @Override
  public @Nullable V peekAndRemove(long key) {
    return delegate.peekAndRemove(Long.valueOf(key));
  }

  @Override
  public boolean containsAndRemove(long key) {
    return delegate.containsAndRemove(Long.valueOf(key));
  }

  @Override
  public void remove(long key) {
    delegate.remove(Long.valueOf(key));
  }

  @Override
  public boolean removeIfEquals(long key, V expectedValue) {
    return delegate.removeIfEquals(Long.valueOf(key), expectedValue);
  }

  @Override
  public @Nullable V peekAndPut(long key, V value) {
    return delegate.peekAndPut(Long.valueOf(key), value);
  }

  @Override
  public void expireAt(long key, long time) {
    delegate.expireAt(Long.valueOf(key), time);
  }

  @Override
  public <@Nullable R> @Nullable R invoke(long key, EntryProcessor<Long, V, R> processor) {
    return delegate.invoke(Long.valueOf(key), processor);
  }

  @Override
  public void mutate(long key, EntryMutator<Long, V> mutator) {
    delegate.mutate(Long.valueOf(key), mutator);
  }

}
