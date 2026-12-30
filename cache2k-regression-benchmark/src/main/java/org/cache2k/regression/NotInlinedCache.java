// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.cache2k.api.Cache;
import org.cache2k.api.ForwardingCache;
import org.openjdk.jmh.annotations.CompilerControl;

/**
 * Forwards to the cache, with the operations of the benchmarks never inlined into the
 * benchmark loop, so the loop always calls the cache: a defined boundary. Behind it the cache
 * code is compiled as usual, its methods inlined into this one.
 *
 * <p>Why: inlined directly, whether the loop that JMH generates inlines {@code get} depends on
 * the timing in each JVM. The first warmup iteration ends with an uncommon trap in the loop, which
 * then runs interpreted until it is compiled again; meanwhile {@code get} may be compiled on its
 * own, and its machine code above {@code InlineSmallCode} is not inlined into the loop any more
 * ({@code already compiled into a big method}). Forks were bimodal, 13.5 against 15.7 ops/µs
 * ({@code CacheBench.getHitLoading}, 100k {@code Integer} keys), which hid the differences
 * between versions. A {@code dontinline} on the interface method does not help: the JIT decides
 * about the implementation, a class of cache2k.
 */
final class NotInlinedCache<K, V> extends ForwardingCache<K, V> {

  private final Cache<K, V> cache;

  NotInlinedCache(Cache<K, V> cache) {
    this.cache = cache;
  }

  @Override
  protected Cache<K, V> delegate() {
    return cache;
  }

  @CompilerControl(CompilerControl.Mode.DONT_INLINE)
  @Override
  public V get(K key) {
    return cache.get(key);
  }

  @CompilerControl(CompilerControl.Mode.DONT_INLINE)
  @Override
  public V peek(K key) {
    return cache.peek(key);
  }

  @CompilerControl(CompilerControl.Mode.DONT_INLINE)
  @Override
  public void put(K key, V value) {
    cache.put(key, value);
  }

}
