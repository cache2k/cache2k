// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheInfo;
import org.cache2k.core.timing.DefaultTimer;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.core.CacheBaseInfo.formatMillisPerLoad;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class CacheBaseInfoTest {

  @Test
  public void testMSecsPerLoadFormatting() {
    double v = 2.3456789;
    assertThat(formatMillisPerLoad(v)).isEqualTo("2.346");
    v = 0.04;
    assertThat(formatMillisPerLoad(v)).isEqualTo("0.04");
  }

  /**
   * Info of a cache with a weigher shows the weight instead of the capacity.
   */
  @Test
  public void infoWithWeigher() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
      .name(CacheBaseInfoTest.class, "infoWithWeigher")
      .weigher((key, value) -> value)
      .maximumWeight(100)
      .build();
    c.put(1, 7);
    InternalCacheInfo info = c.requestInterface(InternalCache.class).getConsistentInfo();
    assertThat(info.getName()).isEqualTo(c.getName());
    assertThat(info.getScanCount()).isGreaterThanOrEqualTo(0);
    assertThat(info.isIntegrityFailure()).isFalse();
    assertThat(info.getFailedIntegrityChecks()).isEmpty();
    assertThat(info.toString())
      .contains("maximumWeight=100, ")
      .contains("currentWeight=7, ");
    c.close();
  }

  @Test
  public void unlimitedCapacityAndWeight() {
    assertThat(formatMillisPerLoad(-1)).isEqualTo("-");
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(Long.MAX_VALUE)
      .build();
    assertThat(c.toString()).contains("capacity=unlimited");
    c.close();
    c = Cache2kBuilder.of(Integer.class, Integer.class)
      .weigher((key, value) -> 1)
      .maximumWeight(Long.MAX_VALUE)
      .build();
    assertThat(c.toString()).contains("maximumWeight=unlimited");
    c.close();
  }

  /**
   * The timer lag is in the statistics, -1 if the cache has no timer.
   */
  @Test
  public void timerLag() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
      .eternal(true)
      .build();
    assertThat(info(c).getTimerLagMillis()).isEqualTo(-1);
    assertThat(c.toString()).contains("timerLagMillis=-1, ");
    c.close();
    c = Cache2kBuilder.of(Integer.class, Integer.class)
      .expireAfterWrite(5, TimeUnit.MINUTES)
      .build();
    assertThat(info(c).getTimerLagMillis()).isEqualTo(DefaultTimer.DEFAULT_TIMER_LAG_MILLIS);
    c.close();
    c = Cache2kBuilder.of(Integer.class, Integer.class)
      .expireAfterWrite(5, TimeUnit.MINUTES)
      .timerLag(1234, TimeUnit.MILLISECONDS)
      .build();
    assertThat(info(c).getTimerLagMillis()).isEqualTo(1234);
    assertThat(c.toString()).contains("timerLagMillis=1234, ");
    c.close();
  }

  private static InternalCacheInfo info(Cache<?, ?> c) {
    return c.requestInterface(InternalCache.class).getInfo();
  }

}
