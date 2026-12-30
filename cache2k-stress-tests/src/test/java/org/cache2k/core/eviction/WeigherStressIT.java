// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.Cache;
import org.cache2k.stress.StressTestingBase;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.atomic.AtomicInteger;

import static java.lang.Long.MAX_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.stress.StressTestingBase.MAX_FINISH_WAIT_MILLIS;

/**
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class WeigherStressIT extends StressTestingBase {

  /**
   * Insert and remove loop in parallel tasks
   */
  @Test
  public void testParallelOnce() {
    final int count = 100000;
    final int threads = 4;
    final int perThread = count / threads;
    Cache<Integer, Integer> c =
      builder()
        .entryCapacity(-1)
        .weigher((key, value) -> value)
        .maximumWeight(MAX_VALUE)
        .build();
    AtomicInteger offset = new AtomicInteger();
    Runnable inserter = () -> {
      int start = offset.getAndAdd(perThread);
      int end = start + perThread;
      for (int i = start; i < end; i++) {
        c.put(i, i);
      }
      for (int i = start; i < end; i++) {
        c.remove(i);
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.setOneShotMode(true);
    // takes considerably longer on ARM with low clock speed
    tst.setOneShotTimeoutMillis(MAX_FINISH_WAIT_MILLIS);
    tst.addTask(threads, inserter);
    tst.run();
    assertThat(getInfo().getTotalWeight())
      .as("total weight is 0")
      .isEqualTo(0);
  }

  /**
   * Insert remove in separate tasks and a cleanup run at the end
   */
  @Test
  public void testInsertRemoveSeparate() {
    final int count = 100000;
    final int threads = 4;
    final int perThread = count / threads;
    Cache<Integer, Integer> c =
      builder()
        .entryCapacity(-1)
        .weigher((key, value) -> value)
        .maximumWeight(MAX_VALUE)
        .build();
    AtomicInteger offsetInsert = new AtomicInteger();
    AtomicInteger offsetRemove = new AtomicInteger();
    Runnable inserter = () -> {
      int start = offsetInsert.getAndAdd(perThread);
      int end = start + perThread;
      for (int i = start; i < end; i++) {
        c.put(i, i);
      }
    };
    Runnable remover = () -> {
      int start = offsetRemove.getAndAdd(perThread);
      int end = start + perThread;
      for (int i = start; i < end; i++) {
        c.remove(i);
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.setTestTimeMillis(4000);
    tst.addTask(threads, inserter);
    tst.addTask(threads, remover);
    tst.run();
    for (int k : c.keys()) {
      c.remove(k);
    }
    assertThat(getInfo().getTotalWeight())
      .as("total weight is 0")
      .isEqualTo(0);
  }

  /**
   * Insert remove in separate tasks and a cleanup run at the end
   */
  @Test
  public void testInsertAndEvict() {
    final int count = 100000;
    final int threads = 4;
    final int perThread = count / threads;
    Cache<Integer, Integer> c =
      builder()
        .entryCapacity(-1)
        .weigher((key, value) -> value)
        .maximumWeight(100)
        .build();
    AtomicInteger offsetInsert = new AtomicInteger();
    Runnable inserter = () -> {
      int start = offsetInsert.getAndAdd(perThread);
      int end = start + perThread;
      for (int i = start; i < end; i++) {
        c.put(i, i);
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.setTestTimeMillis(4000);
    tst.addTask(threads, inserter);
    tst.run();
    for (int k : c.keys()) {
      c.remove(k);
    }
    assertThat(getInfo().getTotalWeight())
      .as("total weight is 0")
      .isEqualTo(0);
  }

}
