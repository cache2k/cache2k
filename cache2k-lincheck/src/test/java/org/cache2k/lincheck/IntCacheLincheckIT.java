// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.lincheck;

import org.cache2k.api.IntCache;
import org.cache2k.api.Cache2kBuilder;
import org.jetbrains.lincheck.datastructures.Validate;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Linearizability of the map operations of {@link IntCache}, the cache with {@code int} keys.
 */
public class IntCacheLincheckIT extends MapOperations {

  private static final AtomicInteger COUNTER = new AtomicInteger();

  private final IntCache<Integer> cache;

  /**
   * Lincheck creates one instance per run of a scenario. A counter makes the name unique: a
   * cache of a run that model checking abandoned is not closed, see {@link #close()}. An anonymous
   * cache would derive its name from the stack, which is slow when instrumented.
   */
  public IntCacheLincheckIT() {
    cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .name(IntCacheLincheckIT.class, "cache" + COUNTER.incrementAndGet())
      .entryCapacity(1000)
      .eternal(true)
      .buildForIntKey();
  }

  /**
   * Lincheck runs this after each completed run. Open caches would pile up in the cache manager,
   * and Lincheck traverses the object graph of each new instance, which then reaches all of them.
   * Not closed in the constructor: model checking abandons a run that it has seen enough of, a
   * lock of its cache may stay held, and close would block.
   */
  @Validate
  public void close() { cache.close(); }

  @Override
  public Integer peek(int key) { return cache.peek(key); }

  @Override
  public boolean containsKey(int key) { return cache.containsKey(key); }

  @Override
  public void put(int key, int value) { cache.put(key, value); }

  @Override
  public boolean putIfAbsent(int key, int value) { return cache.putIfAbsent(key, value); }

  @Override
  public Integer peekAndPut(int key, int value) { return cache.peekAndPut(key, value); }

  @Override
  public boolean replace(int key, int value) { return cache.replace(key, value); }

  @Override
  public boolean replaceIfEquals(int key, int oldValue, int newValue) {
    return cache.replaceIfEquals(key, oldValue, newValue);
  }

  @Override
  public void remove(int key) { cache.remove(key); }

  @Override
  public boolean containsAndRemove(int key) { return cache.containsAndRemove(key); }

  @Override
  public Integer computeIfAbsent(int key, int value) {
    return cache.computeIfAbsent(key, k -> value);
  }

  @Override
  public Integer increment(int key) {
    return cache.invoke(key, e -> {
      int v = e.exists() ? e.getValue() + 1 : 1;
      e.setValue(v);
      return v;
    });
  }

}
