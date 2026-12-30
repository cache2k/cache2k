// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.TimeUnit;

/**
 * Caches with Integer, Long and String keys in one JVM, all used before the measurement,
 * so the type profiles of the shared code see every cache class, like in an application
 * with caches of different key types. A call in the shared code with an implementation per
 * cache class is not inlined by C2 with more than two classes: the type profile of a call
 * site holds two receiver classes, with more the call stays virtual. Generic API only, so the
 * class also runs against older versions of cache2k, back to the move of the API to
 * {@code org.cache2k.api} in 3.0. As in {@link CacheBench}, lookups use
 * other key objects than the cache was filled with.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class MixedBench {

  @Param({"1000", "10000", "100000", "1000000"})
  public int entryCount;

  Cache<Integer, Integer> intCache;
  Cache<Long, Integer> longCache;
  Cache<String, Integer> stringCache;
  Integer[] intKeys;
  Long[] longKeys;
  String[] stringKeys;

  @Setup
  public void setup() {
    intKeys = new Integer[entryCount];
    longKeys = new Long[entryCount];
    stringKeys = new String[entryCount];
    for (int i = 0; i < entryCount; i++) {
      intKeys[i] = i;
      longKeys[i] = (long) i;
      stringKeys[i] = "key-" + i;
    }
    long capacity = entryCount * 2L;
    intCache = Cache2kBuilder.of(Integer.class, Integer.class).entryCapacity(capacity)
      .disableStatistics(true).build();
    longCache = Cache2kBuilder.of(Long.class, Integer.class).entryCapacity(capacity)
      .disableStatistics(true).build();
    stringCache = Cache2kBuilder.of(String.class, Integer.class).entryCapacity(capacity)
      .disableStatistics(true).build();
    // own key objects: a lookup uses an equal key, not the same object, see CacheBench; for
    // int and long keys the cache stores no key object, there it makes no difference
    for (int i = 0; i < entryCount; i++) {
      intCache.put(intKeys[i], i);
      longCache.put(longKeys[i], i);
      stringCache.put("key-" + i, i);
    }
    // profile pollution: all cache classes run through the shared code
    for (int j = 0; j < 200_000; j++) {
      int i = j % entryCount;
      intCache.peek(intKeys[i]);
      longCache.peek(longKeys[i]);
      stringCache.peek(stringKeys[i]);
      intCache.get(intKeys[i]);
      longCache.get(longKeys[i]);
      stringCache.get(stringKeys[i]);
      intCache.put(intKeys[i], i);
      longCache.put(longKeys[i], i);
      stringCache.put(stringKeys[i], i);
    }
  }

  @TearDown
  public void tearDown() {
    intCache.close();
    longCache.close();
    stringCache.close();
  }

  int idx(RandomKeyIndex r) { return r.nextIndex(entryCount); }

  @Benchmark public Integer peekInteger(RandomKeyIndex r) { return intCache.peek(intKeys[idx(r)]); }
  @Benchmark public Integer peekLong(RandomKeyIndex r) { return longCache.peek(longKeys[idx(r)]); }
  @Benchmark public Integer peekString(RandomKeyIndex r) {
    return stringCache.peek(stringKeys[idx(r)]);
  }
  @Benchmark public Integer getString(RandomKeyIndex r) {
    return stringCache.get(stringKeys[idx(r)]);
  }

  /** one hit on each of the three caches */
  @Benchmark public int peekAll3(RandomKeyIndex r) {
    int i = idx(r);
    return intCache.peek(intKeys[i]) + longCache.peek(longKeys[i])
      + stringCache.peek(stringKeys[i]);
  }

  @Benchmark public void putAll3(RandomKeyIndex r) {
    int i = idx(r);
    intCache.put(intKeys[i], i);
    longCache.put(longKeys[i], i);
    stringCache.put(stringKeys[i], i);
  }

}
