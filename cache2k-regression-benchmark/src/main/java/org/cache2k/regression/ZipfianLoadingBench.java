// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.openjdk.jmh.annotations.AuxCounters;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.infra.ThreadParams;

import java.util.concurrent.TimeUnit;

/**
 * A loading cache read with Zipfian distributed keys from a key space larger than the cache, so
 * the cache evicts and loads all the time, like an application cache in front of a slower
 * source. Made to compare variants of the eviction, by how many loads they save and how much
 * heap they need.
 *
 * <p>The load burns CPU ({@link #loadTokens}, {@link Blackhole#consumeCPU}) and returns a new
 * {@link Value} of {@link #valueSize} bytes, so a saved load shows in the throughput and the values in
 * the heap. The counter {@code load} gives the loads per microsecond; with the throughput the
 * miss rate. Run with {@code -prof org.cache2k.regression.HeapProfiler} for the heap.
 *
 * <p>With {@link #shiftPercent} the working set changes every {@link #shiftAccesses} accesses
 * of all threads together: that percentage of the Zipfian ranks gets new keys, the others keep
 * theirs. The ranks that change are spread over the distribution by a hash, so 50 moves about
 * half of the hits, 100 all of them.
 *
 * <p>Uses only the generic {@code Cache} API; a variant switched by an environment variable is
 * compared with {@code run-regression.sh -r worktree -e VAR=value}.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class ZipfianLoadingBench {

  /** Capacity of the cache */
  @Param({"100000"})
  public int entryCount;

  /** Number of distinct keys in percent of the capacity */
  @Param({"200", "500"})
  public int keySpacePercent;

  /** Size of a value in bytes */
  @Param({"1024"})
  public int valueSize;

  /**
   * Cost of a load, see {@link Blackhole#consumeCPU}: 1000 about 2µs, 10000 about 20µs, 100000
   * about 200µs, e.g. a call to a remote service
   */
  @Param({"1000", "10000", "100000"})
  public int loadTokens;

  /** Percentage of the ranks that get new keys at each working set change, 0 for none */
  @Param({"0"})
  public int shiftPercent;

  /** Accesses of all threads between two working set changes */
  @Param({"10000"})
  public int shiftAccesses;

  /**
   * Accesses of all threads, added in chunks of {@link ThreadKeys#CHUNK} so the counter does not
   * become a contention point itself
   */
  final java.util.concurrent.atomic.AtomicLong accesses = new java.util.concurrent.atomic.AtomicLong();

  /** Loads of the current thread, counted by the loader */
  static final ThreadLocal<Counters> COUNTERS = new ThreadLocal<>();

  Cache<Integer, Value> cache;
  int keySpace;
  double zetan;

  @Setup
  public void setup() {
    keySpace = (int) ((long) entryCount * keySpacePercent / 100);
    zetan = ZipfianKeyIndex.zeta(keySpace);
    cache = Cache2kBuilder.of(Integer.class, Value.class)
      .entryCapacity(entryCount)
      // the statistics are not what is measured here, they add a counter per operation
      .disableStatistics(true)
      .loader(this::load)
      .build();
    // fill the cache with the most frequent keys: Zipfian accesses alone reach too few
    // distinct keys, the cache would not be full. Then the accesses fill the history, if on, so
    // the measurement starts in the steady state.
    for (int i = 0; i < entryCount; i++) {
      cache.put(i, new Value(valueSize));
    }
    installGcDebug();
    ZipfianKeyIndex keys = new ZipfianKeyIndex(keySpace, zetan, 4711);
    for (long i = 0; i < 3L * entryCount; i++) {
      cache.get(keys.next());
    }
  }

  /** The cached value, the cache does not take arrays as values */
  public static final class Value {
    final byte[] data;

    Value(int size) {
      data = new byte[size];
    }
  }

  Value load(Integer key) {
    Counters c = COUNTERS.get();
    if (c != null) {
      c.load++;
    }
    Blackhole.consumeCPU(loadTokens);
    return new Value(valueSize);
  }

  /**
   * With {@code -DgcDebug=true}: after each garbage collection print the collection and the
   * state of the cache.
   */
  private void installGcDebug() {
    if (!Boolean.getBoolean("gcDebug")) {
      return;
    }
    for (java.lang.management.GarbageCollectorMXBean gc :
      java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) {
      ((javax.management.NotificationEmitter) gc).addNotificationListener((n, handback) -> {
        com.sun.management.GarbageCollectionNotificationInfo info =
          com.sun.management.GarbageCollectionNotificationInfo.from(
            (javax.management.openmbean.CompositeData) n.getUserData());
        long before = 0;
        long after = 0;
        for (java.lang.management.MemoryUsage u : info.getGcInfo().getMemoryUsageBeforeGc().values()) {
          before += u.getUsed();
        }
        for (java.lang.management.MemoryUsage u : info.getGcInfo().getMemoryUsageAfterGc().values()) {
          after += u.getUsed();
        }
        System.out.println("gcDebug " + info.getGcName() + " / " + info.getGcAction() + " / " +
          info.getGcCause() + " " + info.getGcInfo().getDuration() + "ms " +
          (before >> 20) + "->" + (after >> 20) + "MB " + cache);
      }, null, null);
    }
  }

  @TearDown
  public void tearDown() {
    System.out.println("cache at the end: " + cache);
    cache.close();
  }

  /** The keys of one benchmark thread, a sequence of its own per thread index */
  @State(Scope.Thread)
  public static class ThreadKeys {
    static final int CHUNK = 64;
    ZipfianKeyIndex keys;
    ZipfianLoadingBench bench;
    int count;
    /** Added to a changed rank, a multiple of the key space, so the new keys are distinct */
    int offset;
    int threshold;

    int next() {
      int rank = keys.next();
      if (threshold == 0) {
        return rank;
      }
      if (++count == CHUNK) {
        count = 0;
        long phase = bench.accesses.addAndGet(CHUNK) / bench.shiftAccesses;
        int keySpace = bench.keySpace;
        // wraps before the int overflows; the keys of that phase are long evicted by then
        offset = (int) (phase % (Integer.MAX_VALUE / keySpace - 1)) * keySpace;
      }
      // the hash spreads the changed ranks over the distribution, not only the hot or the cold ones
      return ((rank * 0x9E3779B9) >>> 1) % 100 < threshold ? rank + offset : rank;
    }

    @Setup
    public void setup(ZipfianLoadingBench b, ThreadParams params) {
      keys = new ZipfianKeyIndex(b.keySpace, b.zetan,
        (params.getThreadIndex() + 1) * 0x9E3779B97F4A7C15L);
      bench = b;
      threshold = b.shiftPercent;
    }
  }

  /** Loads per microsecond, reported next to the throughput */
  @AuxCounters(AuxCounters.Type.OPERATIONS)
  @State(Scope.Thread)
  public static class Counters {
    public long load;

    @Setup(Level.Iteration)
    public void setup() {
      load = 0;
      COUNTERS.set(this);
    }
  }

  @Benchmark
  public Value get(ThreadKeys k, Counters c) {
    return cache.get(k.next());
  }

}
