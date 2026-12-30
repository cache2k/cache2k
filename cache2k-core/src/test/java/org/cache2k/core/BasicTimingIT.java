// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.testing.category.TimingTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static java.util.concurrent.TimeUnit.MINUTES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.Cache2kBuilder.of;

/**
 * Tests that need to run separately to test some assumption on timings of current machines.
 * These tests are not meant to run with the normal tests and should only run on a machine
 * without any other load.
 */
@Category(TimingTests.class)
public class BasicTimingIT {

  /**
   * Test the time to generate the toString() output on a cache that has 1M entries.
   * Needs 3 seconds on 2015 hardware.
   */
  @Test(timeout = 4000)
  public void testBigCacheTiming() {
    final int _CACHE_SIZE = 1000000;
    Cache<Integer,Integer> c =
      of(Integer.class, Integer.class)
        .entryCapacity(_CACHE_SIZE)
        .eternal(true)
        .build();
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.put(i, i);
    }
    assertThat(c.toString()).isNotNull();
  }

  @Test
  public void testBigCacheTimingWithUpdate() {
    final int _CACHE_SIZE = 1000000;
    Cache<Integer,Integer> c =
      of(Integer.class, Integer.class)
        .entryCapacity(_CACHE_SIZE)
        .eternal(true)
        .build();
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.put(i, i);
    }
    assertThat(c.toString()).isNotNull();
  }

  @Test
  public void testBigCacheTimingPutRemovePut() {
    final int _CACHE_SIZE = 1000000;
    Cache<Integer,Integer> c =
      of(Integer.class, Integer.class)
        .entryCapacity(_CACHE_SIZE)
        .eternal(true)
        .build();
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.remove(i);
    }
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.put(i, i);
    }
    assertThat(c.toString()).isNotNull();
  }

  @Test
  public void testBigCacheTimingWithExpiry() {
    final int _CACHE_SIZE = 1000000;
    Cache<Integer,Integer> c =
      of(Integer.class, Integer.class)
        .entryCapacity(_CACHE_SIZE)
        .expireAfterWrite(5, MINUTES)
        .build();
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.put(i, i);
    }
    assertThat(c.toString()).isNotNull();
  }

  /**
   * This is slower then {@link #testBigCacheTimingWithUpdate()} since the timer
   * has to be rescheduled.
   */
  @Test
  public void testBigCacheTimingWithExpiryWithUpdate() {
    final int _CACHE_SIZE = 1000000;
    Cache<Integer,Integer> c =
      of(Integer.class, Integer.class)
        .entryCapacity(_CACHE_SIZE)
        .expireAfterWrite(5, MINUTES)
        .build();
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.put(i, i);
    }
    for (int i = 0; i < _CACHE_SIZE; i++) {
      c.put(i, i);
    }
    assertThat(c.toString()).isNotNull();
  }

  @Test
  public void testBigCacheWithEviction() {
    final int _CACHE_SIZE = 1000000;
    Cache<Integer,Integer> c =
      of(Integer.class, Integer.class)
        .entryCapacity(_CACHE_SIZE)
        .eternal(true)
        .build();
    for (int i = 0; i < _CACHE_SIZE * 10; i++) {
      c.put(i, i);
    }
    assertThat(c.toString()).isNotNull();
  }

}
