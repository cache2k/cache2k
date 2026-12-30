// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.lincheck;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.jetbrains.lincheck.datastructures.Validate;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Linearizability of the map operations of {@link Cache} with object keys. Not with
 * {@code Integer} keys: these get the heap cache for {@code int} keys, which
 * {@link IntCacheLincheckIT} covers.
 */
public class CacheLincheckIT extends MapOperations {

  private static final AtomicInteger COUNTER = new AtomicInteger();

  /** For the keys 1 to 4 of {@link MapOperations} */
  private static final String[] KEYS = {"k1", "k2", "k3", "k4"};

  private final Cache<String, Integer> cache;

  /**
   * Lincheck creates one instance per run of a scenario. A counter makes the name unique: a
   * cache of a run that model checking abandoned is not closed, see {@link #close()}. An anonymous
   * cache would derive its name from the stack, which is slow when instrumented.
   */
  public CacheLincheckIT() {
    cache = Cache2kBuilder.of(String.class, Integer.class)
      .name(CacheLincheckIT.class, "cache" + COUNTER.incrementAndGet())
      .entryCapacity(1000)
      .eternal(true)
      .build();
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
  public Integer peek(int key) { return cache.peek(KEYS[key - 1]); }

  @Override
  public boolean containsKey(int key) { return cache.containsKey(KEYS[key - 1]); }

  @Override
  public void put(int key, int value) { cache.put(KEYS[key - 1], value); }

  @Override
  public boolean putIfAbsent(int key, int value) { return cache.putIfAbsent(KEYS[key - 1], value); }

  @Override
  public Integer peekAndPut(int key, int value) { return cache.peekAndPut(KEYS[key - 1], value); }

  @Override
  public boolean replace(int key, int value) { return cache.replace(KEYS[key - 1], value); }

  @Override
  public boolean replaceIfEquals(int key, int oldValue, int newValue) {
    return cache.replaceIfEquals(KEYS[key - 1], oldValue, newValue);
  }

  @Override
  public void remove(int key) { cache.remove(KEYS[key - 1]); }

  @Override
  public boolean containsAndRemove(int key) { return cache.containsAndRemove(KEYS[key - 1]); }

  @Override
  public Integer computeIfAbsent(int key, int value) {
    return cache.computeIfAbsent(KEYS[key - 1], k -> value);
  }

  @Override
  public Integer increment(int key) {
    return cache.invoke(KEYS[key - 1], e -> {
      int v = e.exists() ? e.getValue() + 1 : 1;
      e.setValue(v);
      return v;
    });
  }

}
