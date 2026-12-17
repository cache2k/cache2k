// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.assertj.core.api.Assertions;
import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.core.api.CommonMetrics;
import org.cache2k.core.api.InternalConfig;
import org.cache2k.core.concurrency.ThreadFactoryProvider;
import org.cache2k.operation.CacheControl;
import org.junit.Test;

import java.util.Arrays;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.test.core.StaticUtil.enforceWiredCache;

/**
 * Explicit tests for internal config options
 *
 * @author Jens Wilke
 */
public class InternalConfigTest {

  @Test
  public void config() {
    assertThat(new InternalConfig().builder()
      .evictionSegmentCount(123)
      .config().getEvictionSegmentCount()).isEqualTo(123);
  }

  @Test
  public void evictionSegmentCount() {
    Cache<Object, Object> cache =
      Cache2kBuilder.forUnknownTypes()
        .with(InternalConfig.class, b ->
            b.evictionSegmentCount(32))
        .build();
    assertThat(cache.toString()).contains("eviction31=");
    cache.close();
  }

  /**
   * A weight update in a wired cache runs the eviction of all segments, see
   * {@link SegmentedEviction#evictEventually()}.
   */
  @Test
  public void segmentedEvictionWeightUpdateWiredCache() {
    long maximumWeight = 2_000;
    Cache<Integer, Integer> cache = enforceWiredCache(
      Cache2kBuilder.of(Integer.class, Integer.class)
        .with(InternalConfig.class, b -> b.evictionSegmentCount(2))
        .weigher((key, value) -> value)
        .maximumWeight(maximumWeight))
        .build();
    assertThat(cache.toString()).contains("eviction1=");
    for (int i = 0; i < 1_000; i++) {
      cache.put(i, 1);
    }
    for (int i = 0; i < 1_000; i++) {
      cache.put(i, 10);
    }
    assertThat(CacheControl.of(cache).getTotalWeight())
      .isLessThanOrEqualTo(maximumWeight);
    cache.close();
  }

  @Test
  public void threadFactoryProvider() {
    AtomicBoolean executed = new AtomicBoolean();
    Cache<Object, Object> cache =
      Cache2kBuilder.forUnknownTypes()
        .loader(key -> key)
        .with(InternalConfig.class, b ->
          b.threadFactoryProvider(namePrefix -> {
            executed.set(true);
            return ThreadFactoryProvider.DEFAULT.newThreadFactory(namePrefix);
          }))
        .build();
    cache.loadAll(Arrays.asList(1, 2, 3));
    cache.put(10, 1);
    assertThat(executed.get()).isTrue();
    assertThat(CacheControl.of(cache).sampleStatistics().getPutCount()).isEqualTo(1);
    cache.close();
  }

  @Test
  public void commonMetrics() {
    Cache<Object, Object> cache =
      Cache2kBuilder.forUnknownTypes()
        .with(InternalConfig.class, b -> b
          .commonMetrics(new CommonMetrics.BlackHole())
        )
        .build();
    cache.put(1, 1);
    assertThat(CacheControl.of(cache).sampleStatistics()).isNull();
    cache.close();
  }

}
