// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.stress.StressTestingBase;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.api.Cache;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static java.lang.Runtime.getRuntime;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.core.eviction.AbstractEviction.MAXIMAL_CHUNK_SIZE;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Simple stress test that does a parallel insert with 4 threads.
 *
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class InsertStressIT extends StressTestingBase {

  @Test
  public void test() {
    final int count = 100000;
    final long size = 10000;
    final int threads = 4;
    final int perThread = count / threads;
    Cache<Integer, Integer> c =
      freshCache(Integer.class, Integer.class, null, size, -1);
    AtomicInteger offset = new AtomicInteger();
    Runnable inserter = () -> {
      int start = offset.getAndAdd(perThread);
      int end = start + perThread;
      for (int i = start; i < end; i++) {
        c.put(i, i);
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(threads, inserter);
    tst.run();
    assertThat(getInfo().getSize())
      .as("Within size bound (flaky)")
      .isLessThanOrEqualTo(size +
        getRuntime().availableProcessors() * (MAXIMAL_CHUNK_SIZE / 2));
    // DEBUG System.err.println(c);
  }

}
