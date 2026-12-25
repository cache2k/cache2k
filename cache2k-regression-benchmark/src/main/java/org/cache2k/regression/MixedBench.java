// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Caches with Integer, Long and String keys in one JVM, all used before the measurement,
 * so the type profiles of the shared code see every cache class, like in an application
 * with caches of different key types. A call in the shared code with an implementation per
 * cache class is not inlined by C2 with more than two classes, see
 * {@code doc/design/key-specialisation.md}. Generic API only, so the class also runs against
 * older versions of cache2k.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class MixedBench {

  @Param({"1000", "100000", "1000000"})
  public int entryCount;

  Cache<Integer, Integer> intCache;
  Cache<Long, Integer> longCache;
  Cache<String, Integer> stringCache;
  Integer[] intKeys;
  Long[] longKeys;
  String[] stringKeys;
  int mask;

  @Setup
  public void setup() {
    int len = Integer.highestOneBit(entryCount * 4 - 1) << 1;
    mask = len - 1;
    intKeys = new Integer[len];
    longKeys = new Long[len];
    stringKeys = new String[len];
    for (int i = 0; i < len; i++) {
      intKeys[i] = i % entryCount;
      longKeys[i] = (long) (i % entryCount);
      stringKeys[i] = "key-" + (i % entryCount);
    }
    long capacity = entryCount * 2L;
    intCache = Cache2kBuilder.of(Integer.class, Integer.class).entryCapacity(capacity).build();
    longCache = Cache2kBuilder.of(Long.class, Integer.class).entryCapacity(capacity).build();
    stringCache = Cache2kBuilder.of(String.class, Integer.class).entryCapacity(capacity).build();
    for (int i = 0; i < entryCount; i++) {
      intCache.put(intKeys[i], i);
      longCache.put(longKeys[i], i);
      stringCache.put(stringKeys[i], i);
    }
    // profile pollution: all cache classes run through the shared code
    for (int j = 0; j < 200_000; j++) {
      int i = j & mask;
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

  int idx() { return ThreadLocalRandom.current().nextInt() & mask; }

  @Benchmark public Integer peekInteger() { return intCache.peek(intKeys[idx()]); }
  @Benchmark public Integer peekLong() { return longCache.peek(longKeys[idx()]); }
  @Benchmark public Integer peekString() { return stringCache.peek(stringKeys[idx()]); }
  @Benchmark public Integer getString() { return stringCache.get(stringKeys[idx()]); }

  /** one hit on each of the three caches */
  @Benchmark public int peekAll3() {
    int i = idx();
    return intCache.peek(intKeys[i]) + longCache.peek(longKeys[i])
      + stringCache.peek(stringKeys[i]);
  }

  @Benchmark public void putAll3() {
    int i = idx();
    intCache.put(intKeys[i], i);
    longCache.put(longKeys[i], i);
    stringCache.put(stringKeys[i], i);
  }

}
