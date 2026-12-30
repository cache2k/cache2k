// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.cache2k.api.AnyCache;
import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.IntCache;
import org.cache2k.api.LongCache;
import org.openjdk.jmh.annotations.*;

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

  @Param({"1000", "10000", "100000", "1000000"})
  public int entryCount;

  IntCache<Integer> intCache;
  LongCache<Integer> longCache;
  /** The same caches as {@link Cache}, for the calls with a boxed key */
  Cache<Integer, Integer> intGeneric;
  Cache<Long, Integer> longGeneric;
  Integer[] intKeys;
  Long[] longKeys;

  @Setup
  public void setup() {
    intKeys = new Integer[entryCount];
    longKeys = new Long[entryCount];
    for (int i = 0; i < entryCount; i++) {
      intKeys[i] = i;
      longKeys[i] = (long) i;
    }
    intCache = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(entryCount * 2L).disableStatistics(true).buildForIntKey();
    longCache = Cache2kBuilder.of(Long.class, Integer.class)
      .entryCapacity(entryCount * 2L).disableStatistics(true).buildForLongKey();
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

  int idx(RandomKeyIndex r) { return r.nextIndex(entryCount); }

  // the index is the primitive key; keys >= 128 are not in the Integer cache, so valueOf
  // allocates for most keys

  @Benchmark public Integer intGetPreBoxed(RandomKeyIndex r) {
    return intGeneric.get(intKeys[idx(r)]);
  }
  @Benchmark public Integer intGetBoxing(RandomKeyIndex r) {
    return intGeneric.get(Integer.valueOf(idx(r)));
  }
  @Benchmark public Integer intGetPrimitive(RandomKeyIndex r) {
    return intCache.get(idx(r));
  }
  @Benchmark public void intPutBoxing(RandomKeyIndex r) {
    int i = idx(r);
    intGeneric.put(Integer.valueOf(i), intKeys[i]);
  }
  @Benchmark public void intPutPrimitive(RandomKeyIndex r) {
    int i = idx(r); intCache.put(i, intKeys[i]);
  }
  @Benchmark public Integer longGetPreBoxed(RandomKeyIndex r) {
    return longGeneric.get(longKeys[idx(r)]);
  }
  @Benchmark public Integer longGetBoxing(RandomKeyIndex r) {
    return longGeneric.get(Long.valueOf(idx(r)));
  }
  @Benchmark public Integer longGetPrimitive(RandomKeyIndex r) {
    return longCache.get((long) idx(r));
  }

}
