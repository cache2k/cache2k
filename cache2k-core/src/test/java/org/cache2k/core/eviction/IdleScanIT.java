// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.Cache;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.Cache2kBuilder.of;
import static org.cache2k.pinpoint.Await.joinThread;

/**
 * Idle scan with the real clock and several reader threads, to check on real hardware that the
 * scanner sees the hits of other threads (GitHub issue #206). Each hot key is read by one
 * thread only, so its hit counter is written on one core and read by the scanner thread on
 * another, see the javadoc of {@code Entry.hitCnt}. The idle keys are inserted before the hot
 * keys, so they are evicted in front of them: this found that the hot keys were scanned twice
 * in a short time and evicted, before the idle stamp. Runs for about four seconds.
 *
 * @see IdleScanTest
 */
@Category(SlowTests.class)
public class IdleScanIT {

  static final long IDLE_SCAN_MILLIS = 500;
  static final long RUN_MILLIS = 4_000;
  /** A hot key is read every 50ms, ten times per idle scan time */
  static final long READ_INTERVAL_MILLIS = 50;
  static final int THREADS = 4;
  static final int HOT_KEYS = 100;
  static final int IDLE_KEYS = 1_000;

  @Test(timeout = 30_000)
  public void readEntriesStayIdleEntriesEvicted() throws Exception {
    AtomicIntegerArray loads = new AtomicIntegerArray(HOT_KEYS);
    Cache<Integer, Integer> cache = of(Integer.class, Integer.class)
      .idleScanTime(IDLE_SCAN_MILLIS, MILLISECONDS)
      .loader(k -> {
        loads.incrementAndGet(k);
        return k;
      })
      .build();
    for (int k = HOT_KEYS; k < HOT_KEYS + IDLE_KEYS; k++) {
      cache.put(k, k);
    }
    long stopTime = System.currentTimeMillis() + RUN_MILLIS;
    AtomicReference<Throwable> failure = new AtomicReference<>();
    List<Thread> threads = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      int thread = i;
      Thread t = new Thread(() -> {
        try {
          while (System.currentTimeMillis() < stopTime && failure.get() == null) {
            for (int k = thread; k < HOT_KEYS; k += THREADS) {
              assertThat(cache.get(k)).isEqualTo(k);
            }
            Thread.sleep(READ_INTERVAL_MILLIS);
          }
        } catch (Throwable ex) {
          failure.compareAndSet(null, ex);
        }
      }, "idle-scan-reader-" + i);
      threads.add(t);
      t.start();
    }
    for (Thread t : threads) {
      joinThread(t);
    }
    if (failure.get() != null) {
      throw new AssertionError("reader thread failed", failure.get());
    }
    for (int k = 0; k < HOT_KEYS; k++) {
      assertThat(loads.get(k))
        .as("key %d is read every %dms and never evicted, %s", k, READ_INTERVAL_MILLIS, cache)
        .isEqualTo(1);
    }
    assertThat(cache.asMap().keySet())
      .as("idle keys evicted, %s", cache)
      .allMatch(k -> k < HOT_KEYS)
      .hasSize(HOT_KEYS);
    cache.close();
  }

}
