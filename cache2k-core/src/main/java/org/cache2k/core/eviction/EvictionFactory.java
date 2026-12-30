// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.operation.Weigher;
import org.jspecify.annotations.Nullable;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.core.SegmentedEviction;

/**
 * @author Jens Wilke
 */
public class EvictionFactory {

  /**
   * Constructs an eviction segment, e.g. {@code ClockProPlusEviction::new}.
   */
  @FunctionalInterface
  public interface SegmentFactory {
    Eviction create(HeapCacheForEviction hc, InternalEvictionListener listener, long maxSize,
                    Weigher weigher, long maxWeight, boolean noChunking);
  }

  /**
   * Eviction with {@link ClockProPlusEviction} segments.
   *
   * @see #constructEviction(InternalCacheBuildContext, HeapCacheForEviction,
   *      InternalEvictionListener, Cache2kConfig, int, SegmentFactory)
   */
  public Eviction constructEviction(InternalCacheBuildContext<?, ?> ctx,
                                    HeapCacheForEviction hc, InternalEvictionListener l,
                                    Cache2kConfig config, int availableProcessors) {
    return constructEviction(ctx, hc, l, config, availableProcessors, ClockProPlusEviction::new);
  }

  /**
   * Construct segmented or queued eviction. For the moment hard coded.
   * If capacity is at least 1000 we use 2 segments if 2 or more CPUs are available.
   * Segmenting the eviction only improves for lots of concurrent inserts or evictions,
   * there is no effect on read performance.
   */
  public Eviction constructEviction(InternalCacheBuildContext<?, ?> ctx,
                                    HeapCacheForEviction hc, InternalEvictionListener l,
                                    Cache2kConfig config, int availableProcessors,
                                    SegmentFactory segmentFactory) {
    return constructEviction(ctx, hc, l, config, availableProcessors, segmentFactory,
      ctx.internalConfig().getColdStorage());
  }

  /**
   * @param coldStorage creates the cold storage of each segment, {@code null} for none, see
   *                    {@link ColdStorage}; ignored with an eviction listener or a weigher
   */
  public Eviction constructEviction(InternalCacheBuildContext<?, ?> ctx,
                                    HeapCacheForEviction hc, InternalEvictionListener l,
                                    Cache2kConfig config, int availableProcessors,
                                    SegmentFactory segmentFactory,
                                    ColdStorage.@Nullable Factory coldStorage) {
    boolean strictEviction = config.isStrictEviction();
    boolean boostConcurrency = config.isBoostConcurrency();
    long maximumWeight = config.getMaximumWeight();
    long entryCapacity = config.getEntryCapacity();
    Weigher weigher = null;
    if (config.getWeigher() != null) {
      weigher = (Weigher) ctx.createCustomization(config.getWeigher());
      if (maximumWeight <= 0) {
        throw new IllegalArgumentException(
          "maximumWeight > 0 expected. Weigher requires to set maximumWeight");
      }
      entryCapacity = -1;
    } else {
      if (entryCapacity < 0) {
        entryCapacity = Cache2kConfig.DEFAULT_ENTRY_CAPACITY;
      }
      if (entryCapacity == 0) {
        throw new IllegalArgumentException("entryCapacity of 0 is not supported.");
      }
    }
    int segmentCountOverride = ctx.internalConfig().getEvictionSegmentCount();
    Eviction eviction = null;
    if (weigher == null && !strictEviction && segmentCountOverride <= 0
      && entryCapacity >= AbstractEviction.MIN_LIMIT_TO_SPLIT) {
      eviction = splittable(hc, l, entryCapacity, segmentFactory);
    }
    if (eviction == null) {
      eviction = fixedSegments(hc, l, entryCapacity, maximumWeight, weigher, strictEviction,
        boostConcurrency, availableProcessors, segmentCountOverride, segmentFactory);
    }
    if (coldStorage != null) {
      for (Eviction segment : eviction.getSegments()) {
        if (segment instanceof AbstractEviction) {
          ((AbstractEviction) segment).initColdStorage(coldStorage);
        }
      }
    }
    if (config.getIdleScanTime() != null) {
      IdleStampClock idleStampClock = new IdleStampClock(ctx.getTimeReference(),
        ctx.getTimeReference().toTicks(config.getIdleScanTime()));
      IdleScan idleScan = new IdleScan(ctx.createScheduler(), eviction, idleStampClock);
      eviction = new IdleScanEviction(eviction, idleScan);
    }
    return eviction;
  }

  /**
   * One segment that splits when more threads insert at the same time, or {@code null} if the
   * implementation does not support it, see {@link AbstractEviction#isSplittable()}.
   */
  private static @Nullable Eviction splittable(HeapCacheForEviction hc,
                                               InternalEvictionListener l, long entryCapacity,
                                               SegmentFactory segmentFactory) {
    Eviction first = segmentFactory.create(hc, l, entryCapacity, null, -1, false);
    if (!(first instanceof AbstractEviction) || !((AbstractEviction) first).isSplittable()) {
      return null;
    }
    return new SegmentedEviction((AbstractEviction) first, entryCapacity,
      limit -> segmentFactory.create(hc, l, limit, null, -1, false));
  }

  private static Eviction fixedSegments(HeapCacheForEviction hc, InternalEvictionListener l,
                                        long entryCapacity, long maximumWeight,
                                        @Nullable Weigher weigher, boolean strictEviction,
                                        boolean boostConcurrency, int availableProcessors,
                                        int segmentCountOverride,
                                        SegmentFactory segmentFactory) {
    int segmentCount =
      EvictionFactory.determineSegmentCount(
        strictEviction, availableProcessors,
        boostConcurrency, entryCapacity, maximumWeight, segmentCountOverride);
    Eviction[] segments = new Eviction[segmentCount];
    long maxSize = EvictionFactory.determineMaxSize(entryCapacity, segmentCount);
    long maxWeight = EvictionFactory.determineMaxWeight(maximumWeight, segmentCount);
    for (int i = 0; i < segments.length; i++) {
      segments[i] = segmentFactory.create(hc, l, maxSize, weigher, maxWeight, strictEviction);
    }
    return segmentCount == 1 ? segments[0] : new SegmentedEviction(segments);
  }

  public static long determineMaxSize(long entryCapacity, int segmentCount) {
    if (entryCapacity < 0) {
      return -1;
    }
    if (entryCapacity == Long.MAX_VALUE) {
      return Long.MAX_VALUE;
    }
    long maxSize = entryCapacity / segmentCount;
    if (entryCapacity % segmentCount > 0) {
      maxSize++;
    }
    return maxSize;
  }

  public static long determineMaxWeight(long maximumWeight, int segmentCount) {
    if (maximumWeight < 0) {
      return -1;
    }
    long maxWeight = maximumWeight / segmentCount;
    if (maximumWeight == Long.MAX_VALUE) {
      return Long.MAX_VALUE;
    } else if (maximumWeight % segmentCount > 0) {
      maxWeight++;
    }
    return maxWeight;
  }

  /**
   * Determine number of segments based on the the available processors.
   * For small cache sizes, no segmentation happens at all.
   */
  public static int determineSegmentCount(boolean strictEviction, int availableProcessors,
                                          boolean boostConcurrency, long entryCapacity,
                                          long maxWeight, int segmentCountOverride) {
    long segmentationCutoffCapacity = 1000;
    assert segmentationCutoffCapacity < Cache2kConfig.DEFAULT_ENTRY_CAPACITY;
    if (strictEviction) {
      return 1;
    }
    if (entryCapacity >= 0 && entryCapacity < segmentationCutoffCapacity) {
      return 1;
    }
    if (maxWeight >= 0 && maxWeight < segmentationCutoffCapacity) {
      return 1;
    }
    int segmentCount = 1;
    if (availableProcessors > 1) {
      segmentCount = 2;
      if (boostConcurrency) {
        segmentCount = 2 << (31 - Integer.numberOfLeadingZeros(availableProcessors));
      }
    }
    if (segmentCountOverride > 0) {
      segmentCount = 1 << (32 - Integer.numberOfLeadingZeros(segmentCountOverride - 1));
    } else {
      int maxSegments = availableProcessors * 2;
      segmentCount = Math.min(segmentCount, maxSegments);
    }
    return segmentCount;
  }

}
