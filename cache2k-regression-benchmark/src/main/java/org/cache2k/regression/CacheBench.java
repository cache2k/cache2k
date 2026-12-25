// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Basic operations on one cache with {@code Integer}, {@code Long} or {@code String} keys,
 * uniformly random out of {@code entryCount} keys: hit, hit on a loading cache, update, and
 * load with eviction at a capacity of a tenth of the keys (about 90% misses).
 *
 * <p>Uses only the generic {@code Cache} API, so the class also runs against older versions of
 * cache2k. Keys are created in advance, the benchmark does not allocate keys. With 1000 entries
 * the data fits into the L2 cache, with 100000 into a L3 cache of 8 MB, with 1000000 not.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class CacheBench {

  @Param({"Integer", "Long", "String"})
  public String keyType;

  @Param({"1000", "100000", "1000000"})
  public int entryCount;

  Object[] keys;
  int mask;

  @Setup
  public void setupKeys() {
    int len = Integer.highestOneBit(entryCount * 4 - 1) << 1;
    mask = len - 1;
    keys = new Object[len];
    for (int i = 0; i < len; i++) {
      keys[i] = key(i % entryCount);
    }
  }

  Object key(int i) {
    switch (keyType) {
      case "Integer": return Integer.valueOf(i);
      case "Long": return Long.valueOf(i);
      default: return "key-" + i;
    }
  }

  Class<?> keyClass() {
    switch (keyType) {
      case "Integer": return Integer.class;
      case "Long": return Long.class;
      default: return String.class;
    }
  }

  Object randomKey() {
    return keys[ThreadLocalRandom.current().nextInt() & mask];
  }

  @SuppressWarnings("unchecked")
  Cache<Object, Integer> build(long capacity, boolean loading) {
    Cache2kBuilder<Object, Integer> b =
      (Cache2kBuilder<Object, Integer>) Cache2kBuilder.of(keyClass(), Integer.class);
    b.entryCapacity(capacity);
    if (loading) {
      b.loader(k -> 42);
    }
    return b.build();
  }

  void fill(Cache<Object, Integer> c) {
    for (int i = 0; i < entryCount; i++) {
      c.put(key(i), i);
    }
  }

  @State(Scope.Benchmark)
  public static class Filled {
    Cache<Object, Integer> cache;
    @Setup
    public void setup(CacheBench b) {
      cache = b.build(b.entryCount * 2L, false);
      b.fill(cache);
    }

    @TearDown
    public void tearDown() {
      cache.close();
    }
  }

  @State(Scope.Benchmark)
  public static class FilledLoading {
    Cache<Object, Integer> cache;
    @Setup
    public void setup(CacheBench b) {
      cache = b.build(b.entryCount * 2L, true);
      b.fill(cache);
    }

    @TearDown
    public void tearDown() {
      cache.close();
    }
  }

  /** capacity a tenth of the keys, about 90% misses */
  @State(Scope.Benchmark)
  public static class SmallLoading {
    Cache<Object, Integer> cache;
    @Setup
    public void setup(CacheBench b) {
      cache = b.build(Math.max(1, b.entryCount / 10), true);
    }

    @TearDown
    public void tearDown() {
      cache.close();
    }
  }

  @Benchmark public Integer getHit(Filled s) { return s.cache.get(randomKey()); }
  @Benchmark public Integer peekHit(Filled s) { return s.cache.peek(randomKey()); }
  @Benchmark public Integer getHitLoading(FilledLoading s) { return s.cache.get(randomKey()); }
  @Benchmark public void putUpdate(Filled s) { Object k = randomKey(); s.cache.put(k, 1); }
  @Benchmark public Integer getLoadEvict(SmallLoading s) { return s.cache.get(randomKey()); }

}
