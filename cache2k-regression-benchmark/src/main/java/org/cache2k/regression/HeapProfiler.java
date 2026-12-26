// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import com.sun.management.GarbageCollectionNotificationInfo;
import org.openjdk.jmh.infra.BenchmarkParams;
import org.openjdk.jmh.infra.IterationParams;
import org.openjdk.jmh.profile.InternalProfiler;
import org.openjdk.jmh.results.AggregationPolicy;
import org.openjdk.jmh.results.IterationResult;
import org.openjdk.jmh.results.Result;
import org.openjdk.jmh.results.ScalarResult;

import javax.management.ListenerNotFoundException;
import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.NotificationListener;
import javax.management.openmbean.CompositeData;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Memory of the benchmark JVM per iteration, in MB:
 * <ul>
 *   <li>{@code heap.used.max}, {@code heap.used.avg}: the used heap, garbage included, sampled
 *   every {@value #INTERVAL_MILLIS} milliseconds</li>
 *   <li>{@code heap.live.max}, {@code heap.live.avg}: the used heap right after each garbage
 *   collection, the memory that survived it, from the GC notifications. Old garbage that a young
 *   collection does not reach is included, so it is an upper bound of the live data. Without a
 *   collection in the iteration, the value after the last one.</li>
 * </ul>
 * Usage: {@code -prof org.cache2k.regression.HeapProfiler}. JMH reports the maximum of the
 * iterations as maximum, the average as average.
 */
public class HeapProfiler implements InternalProfiler {

  static final long INTERVAL_MILLIS = 10;
  private static final double MB = 1024 * 1024;

  private final Set<String> heapPools = new HashSet<>();
  private final NotificationListener listener = this::afterGc;
  private volatile boolean running;
  private Thread sampler;
  private long usedMax;
  private double usedSum;
  private long usedCount;
  private long liveMax;
  private double liveSum;
  private long liveCount;
  /** Heap after the last collection, also of an earlier iteration */
  private long lastLive = -1;

  public HeapProfiler() {
    for (MemoryPoolMXBean p : ManagementFactory.getMemoryPoolMXBeans()) {
      if (p.getType() == MemoryType.HEAP) {
        heapPools.add(p.getName());
      }
    }
  }

  @Override
  public String getDescription() {
    return "Used heap sampled and heap after each GC, maximum and average per iteration";
  }

  @Override
  public void beforeIteration(BenchmarkParams benchmarkParams, IterationParams iterationParams) {
    synchronized (this) {
      usedMax = liveMax = usedCount = liveCount = 0;
      usedSum = liveSum = 0;
    }
    for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
      ((NotificationEmitter) gc).addNotificationListener(listener, null, null);
    }
    running = true;
    List<MemoryPoolMXBean> pools = new ArrayList<>();
    for (MemoryPoolMXBean p : ManagementFactory.getMemoryPoolMXBeans()) {
      if (p.getType() == MemoryType.HEAP) {
        pools.add(p);
      }
    }
    sampler = new Thread(() -> {
      while (running) {
        long used = 0;
        for (MemoryPoolMXBean p : pools) {
          used += p.getUsage().getUsed();
        }
        synchronized (this) {
          usedMax = Math.max(usedMax, used);
          usedSum += used;
          usedCount++;
        }
        try {
          Thread.sleep(INTERVAL_MILLIS);
        } catch (InterruptedException ex) {
          return;
        }
      }
    }, "heap-profiler");
    sampler.setDaemon(true);
    sampler.start();
  }

  private void afterGc(Notification n, Object handback) {
    if (!GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(n.getType())) {
      return;
    }
    GarbageCollectionNotificationInfo info =
      GarbageCollectionNotificationInfo.from((CompositeData) n.getUserData());
    long live = 0;
    for (Map.Entry<String, MemoryUsage> e : info.getGcInfo().getMemoryUsageAfterGc().entrySet()) {
      if (heapPools.contains(e.getKey())) {
        live += e.getValue().getUsed();
      }
    }
    synchronized (this) {
      liveMax = Math.max(liveMax, live);
      liveSum += live;
      liveCount++;
      lastLive = live;
    }
  }

  @Override
  public Collection<? extends Result> afterIteration(BenchmarkParams benchmarkParams,
                                                     IterationParams iterationParams,
                                                     IterationResult result) {
    running = false;
    try {
      sampler.join(1000);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
    }
    for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
      try {
        ((NotificationEmitter) gc).removeNotificationListener(listener);
      } catch (ListenerNotFoundException ignore) { }
    }
    List<Result> results = new ArrayList<>();
    synchronized (this) {
      if (usedCount > 0) {
        results.add(new ScalarResult("heap.used.max", usedMax / MB, "MB", AggregationPolicy.MAX));
        results.add(new ScalarResult("heap.used.avg", usedSum / usedCount / MB, "MB",
          AggregationPolicy.AVG));
      }
      if (liveCount > 0) {
        results.add(new ScalarResult("heap.live.max", liveMax / MB, "MB", AggregationPolicy.MAX));
        results.add(new ScalarResult("heap.live.avg", liveSum / liveCount / MB, "MB",
          AggregationPolicy.AVG));
      } else if (lastLive >= 0) {
        results.add(new ScalarResult("heap.live.max", lastLive / MB, "MB", AggregationPolicy.MAX));
        results.add(new ScalarResult("heap.live.avg", lastLive / MB, "MB", AggregationPolicy.AVG));
      }
    }
    return results;
  }

}
