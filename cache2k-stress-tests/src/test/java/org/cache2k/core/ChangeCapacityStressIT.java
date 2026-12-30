// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.stress.StressTestingBase;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static java.lang.Math.max;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.operation.CacheInfo.of;

/**
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class ChangeCapacityStressIT extends StressTestingBase {

  @Test
  public void test() {
    Random random = new Random(1802);
    final int count = 10000;
    final long maximumSize = count / 2;
    final int threads = 4;
    final int perThread = count / threads;
    Cache<Integer, Integer> c =
      builder()
        .entryCapacity(maximumSize)
        .build();
    AtomicInteger offset = new AtomicInteger();
    AtomicLong shrinkCount = new AtomicLong();
    for (int i = 0; i < maximumSize + 123; i++) {
      c.put(i, 1);
    }
    // System.err.println(c);
    Runnable putAndCheck = () -> {
      int start = offset.getAndAdd(perThread);
      int end = start + perThread;
      for (int i = start; i < end; i++) {
        c.put(i, 1);
        c.containsKey(i);
      }
    };
    Runnable changeCapacity = () -> {
      long currentCapacity = of(c).getEntryCapacity();
      long newCapacity = currentCapacity
        + maximumSize / 5 - random.nextInt((int) maximumSize / 2);
      newCapacity = max(maximumSize / 4, newCapacity);
      if (newCapacity < currentCapacity) {
        shrinkCount.incrementAndGet();
      }
      long sizeBeforeCapacityChange = c.asMap().size();
      getInternalCache().getEviction().changeCapacity(newCapacity);
      long effectiveCapacity = getInfo().getHeapCapacity();
      // System.err.println(c);
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(4, putAndCheck);
    tst.addTask(changeCapacity);
    tst.setTestTimeMillis(5000);
    tst.run();
    // We can only assert the capacity limit at the end, because the pressure of concurrent tasks
    // inserts may push beyond one eviction task
    long effectiveCapacity = getInfo().getHeapCapacity();
    // System.err.println(c);
    // This is currently flaky in the case that a chunk size of 1 is used.
    // Assumption: Improve by evicting chunk based
    assertThat(getInternalCache().getTotalEntryCount())
      .as("cache meeting cap limit (flaky)")
      .isLessThanOrEqualTo(effectiveCapacity + threads);
    assertThat(countEntriesViaIteration()).isEqualTo(getInfo().getSize());
    // assertTrue("shrunk at least once, theoretically flaky", shrinkCount.get() > 0);
  }

}
