// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.TimeUnit;

/**
 * Basic operations on one cache with {@code Integer}, {@code Long} or {@code String} keys,
 * uniformly random, see {@link RandomKeyIndex}: hit, hit on a loading cache and update on a cache
 * filled with {@code entryCount} entries, out of {@code entryCount} keys; load with eviction on a
 * cache with a capacity of {@code entryCount}, out of ten times as many keys (about 90% misses).
 * So {@code entryCount} is the number of entries in the cache, like in the other benchmarks of
 * this module.
 *
 * <p>Uses only the generic {@code Cache} API, so the class also runs against older versions of
 * cache2k, back to the move of the API to {@code org.cache2k.api} in 3.0. Keys are created in advance, the benchmark does not allocate keys. With 1000 entries
 * the data fits into the L2 cache, with 100000 into a L3 cache of 8 MB, with 1000000 not.
 *
 * <p>The cache is filled with other key objects than the lookups use, equal but not the same,
 * like in an application: a lookup runs the whole critical path including {@code equals} on
 * the key, which reads the key data of both objects. Keep it so, with the same objects the
 * identity check in front of {@code equals} would skip that.
 *
 * <p>{@code call}: {@code proxy}, the default, calls the cache through {@link NotInlinedCache},
 * never inlined into the benchmark loop, so the result does not depend on whether the JIT
 * inlines the cache in a JVM, see there; for comparisons between versions. {@code direct} calls
 * the cache itself, inlined or not, as it turns out per JVM: {@code -p call=direct}.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class CacheBench {

  @Param({"Integer", "Long", "String"})
  public String keyType;

  @Param({"1000", "10000", "100000", "1000000"})
  public int entryCount;

  @Param({"proxy"})
  public String call;

  /** One key object per entry, so a hit reads no more than the cache needs */
  Object[] keys;

  @Setup
  public void setupKeys() {
    keys = new Object[entryCount];
    for (int i = 0; i < entryCount; i++) {
      keys[i] = key(i);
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

  Object randomKey(RandomKeyIndex r) {
    return keys[r.nextIndex(entryCount)];
  }

  @SuppressWarnings("unchecked")
  Cache<Object, Integer> build(long capacity, boolean loading) {
    Cache2kBuilder<Object, Integer> b =
      (Cache2kBuilder<Object, Integer>) Cache2kBuilder.of(keyClass(), Integer.class);
    b.entryCapacity(capacity);
    // the statistics are not what is measured here, they add a counter per operation
    b.disableStatistics(true);
    if (loading) {
      b.loader(k -> 42);
    }
    Cache<Object, Integer> cache = b.build();
    return "direct".equals(call) ? cache : new NotInlinedCache<>(cache);
  }

  void fill(Cache<Object, Integer> c) {
    // own key objects: a lookup uses an equal key, not the same object, like in an application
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

  /**
   * Capacity {@code entryCount}, ten times as many keys, about 90% misses. Own key objects, ten
   * times as many as {@link CacheBench#keys}; with {@code String} keys and 1000000 entries about
   * 700 MB.
   */
  @State(Scope.Benchmark)
  public static class SmallLoading {
    Cache<Object, Integer> cache;
    Object[] keys;
    @Setup
    public void setup(CacheBench b) {
      cache = b.build(b.entryCount, true);
      keys = new Object[b.entryCount * 10];
      for (int i = 0; i < keys.length; i++) {
        keys[i] = b.key(i);
      }
    }

    Object randomKey(RandomKeyIndex r) {
      return keys[r.nextIndex(keys.length)];
    }

    /**
     * With {@code -jvmArgsAppend -Dcache2k.bench.printCache=true} the state of the cache after
     * the iterations is printed, e.g. to read the counters of the eviction.
     */
    @TearDown
    public void tearDown() {
      if (Boolean.getBoolean("cache2k.bench.printCache")) {
        System.out.println(cache);
      }
      cache.close();
    }
  }

  @Benchmark public Integer getHit(Filled s, RandomKeyIndex r) {
    return s.cache.get(randomKey(r));
  }
  @Benchmark public Integer peekHit(Filled s, RandomKeyIndex r) {
    return s.cache.peek(randomKey(r));
  }
  @Benchmark public Integer getHitLoading(FilledLoading s, RandomKeyIndex r) {
    return s.cache.get(randomKey(r));
  }
  @Benchmark public void putUpdate(Filled s, RandomKeyIndex r) {
    Object k = randomKey(r); s.cache.put(k, 1);
  }
  @Benchmark public Integer getLoadEvict(SmallLoading s, RandomKeyIndex r) {
    return s.cache.get(s.randomKey(r));
  }

}
