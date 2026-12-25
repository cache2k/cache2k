// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.cache2k.AnyCache;
import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.IntCache;
import org.cache2k.LongCache;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Boxed vs. primitive key on the same cache, the boxed calls through the {@link Cache}
 * interface, the primitive calls through {@link IntCache} and {@link LongCache}, which have no
 * methods with a key object. The "PreBoxed" variants use keys boxed in
 * advance (the best case for boxing, as in {@link CacheBench}), the "Boxing" variants box at
 * the call, like typical code with primitive keys does.
 *
 * <p>Needs {@code IntCache} and {@code LongCache}, which exist since cache2k 3.0, so it does
 * not run against older versions.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class PrimitiveBench {

  @Param({"1000", "100000", "1000000"})
  public int entryCount;

  IntCache<Integer> intCache;
  LongCache<Integer> longCache;
  /** The same caches as {@link Cache}, for the calls with a boxed key */
  Cache<Integer, Integer> intGeneric;
  Cache<Long, Integer> longGeneric;
  Integer[] intKeys;
  Long[] longKeys;
  int mask;

  @Setup
  public void setup() {
    int len = Integer.highestOneBit(entryCount * 4 - 1) << 1;
    mask = len - 1;
    intKeys = new Integer[len];
    longKeys = new Long[len];
    for (int i = 0; i < len; i++) {
      intKeys[i] = i % entryCount;
      longKeys[i] = (long) (i % entryCount);
    }
    intCache = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(entryCount * 2L).buildForIntKey();
    longCache = Cache2kBuilder.of(Long.class, Integer.class)
      .entryCapacity(entryCount * 2L).buildForLongKey();
    intGeneric = genericCache(intCache);
    longGeneric = genericCache(longCache);
    for (int i = 0; i < entryCount; i++) {
      intCache.put(i, i);
      longCache.put(i, i);
    }
  }

  @TearDown
  public void tearDown() {
    intCache.close();
    longCache.close();
  }

  @SuppressWarnings("unchecked")
  static <K> Cache<K, Integer> genericCache(AnyCache<K, Integer> cache) {
    return cache.requestInterface(Cache.class);
  }

  int idx() { return ThreadLocalRandom.current().nextInt() & mask; }

  // keys >= 128 are not in the Integer cache, so valueOf allocates for most keys
  int primKey(int i) { return i % entryCount; }

  @Benchmark public Integer intGetPreBoxed() { return intGeneric.get(intKeys[idx()]); }
  @Benchmark public Integer intGetBoxing() {
    return intGeneric.get(Integer.valueOf(primKey(idx())));
  }
  @Benchmark public Integer intGetPrimitive() { return intCache.get(primKey(idx())); }
  @Benchmark public void intPutBoxing() {
    int i = idx();
    intGeneric.put(Integer.valueOf(primKey(i)), intKeys[i]);
  }
  @Benchmark public void intPutPrimitive() { int i = idx(); intCache.put(primKey(i), intKeys[i]); }
  @Benchmark public Integer longGetPreBoxed() { return longGeneric.get(longKeys[idx()]); }
  @Benchmark public Integer longGetBoxing() {
    return longGeneric.get(Long.valueOf(primKey(idx())));
  }
  @Benchmark public Integer longGetPrimitive() { return longCache.get((long) primKey(idx())); }

}
