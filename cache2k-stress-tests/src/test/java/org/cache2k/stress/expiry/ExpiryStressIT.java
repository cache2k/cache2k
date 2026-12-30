// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress.expiry;

import org.cache2k.stress.StressTestingBase;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;

import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static java.util.Arrays.asList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.pinpoint.Await.awaitLatch;

/**
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class ExpiryStressIT extends StressTestingBase {

  /**
   * Trigger loads and close the cache. Should trigger races with timer, loader
   * and cache shutdown.
   */
  @Test
  public void createAndDestroyCacheStress() {
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(4, () -> {
      Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
        .entryCapacity(DEFAULT_MAX_SIZE)
        .refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT)
        .expireAfterWrite(1, TimeUnit.MILLISECONDS)
        .loader(new IdentIntSource())
        .build();
      c.get(1);
      c.get(2);
      c.get(3);
      c.loadAll(asList(5, 6, 7));
      c.close();
    });
    tst.setTestTimeMillis(1000);
    tst.run();
  }

  @Test
  public void multipleUpdatesAllExpiresStress() {
    Executor commonExecutor = ForkJoinPool.commonPool();
    AtomicLong executionCount = new AtomicLong();
    Executor localExecutor = command -> commonExecutor.execute(() -> {
      executionCount.incrementAndGet();
      command.run();
    });
    Cache<Integer, Integer> c = builder(Integer.class, Integer.class)
      .refreshAhead(false)
      .keepDataAfterExpired(false)
      .expireAfterWrite(1234, TimeUnit.MILLISECONDS)
      .sharpExpiry(true)
      .executor(localExecutor)
      .build();
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(2, () -> {
      Random r = new Random();
      for (int i = 0; i < 1000; i++) {
        int k = r.nextInt(20);
        c.put(k, k);
      }
    });
    tst.addTask(2, () -> {
      Random r = new Random();
      for (int i = 0; i < 1000; i++) {
        int k = r.nextInt(20);
        c.replaceIfEquals(k, k, k);
      }
    });
    tst.addTask(2, () -> {
      Random r = new Random();
      for (int i = 0; i < 1000; i++) {
        int k = r.nextInt(20);
        c.put(k, k);
        c.replaceIfEquals(k, k, k);
      }
    });
    tst.setTestTimeMillis(3 * 1000);
    tst.run();
    await(3234, () -> getInfo().getSize() == 0);
    assertThat(executionCount.get())
      .as("Local executor was used for expiry")
      .isGreaterThan(0);
  }

  public void loadAndExpireRace(boolean refresh, boolean keep) {
    final int minimalLoaderThreads = MINIMAL_LOADER_THREADS;
    final int maxThreads = 2;
    final int maxRequests = minimalLoaderThreads / maxThreads;
    final long expiryMillis = MINIMAL_TICK_MILLIS;
    Cache<Integer, Integer> c = builder(Integer.class, Integer.class)
      .setup(rb -> { if (refresh) { rb.refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT); } })
      .refreshExecutor(SHARED_EXECUTOR)
      .keepDataAfterExpired(keep)
      .expireAfterWrite(expiryMillis, TimeUnit.MILLISECONDS)
      .loader(key -> {
        sleep(expiryMillis);
        return key;
      })
      .build();
    AtomicLong loadsInitiated = new AtomicLong();
    ThreadingStressTester tst = new ThreadingStressTester();
    Runnable wildReload = () -> {
      Random random = new Random();
      int cnt = 0;
      CountDownLatch countDown = new CountDownLatch(maxRequests);
      for (int i = 0; i < maxRequests; i++) {
        c.reloadAll(asList(random.nextInt(33))).handle((unused, throwable) -> {
          countDown.countDown(); return null;
        });
        cnt++;
      }
      loadsInitiated.addAndGet(cnt);
      try {
        awaitLatch(countDown);
        // System.out.println("cycle");
      } catch (InterruptedException ignore) {
        Thread.currentThread().interrupt();
      }
    };
    tst.addTask(maxThreads, wildReload);
    tst.setTestTimeMillis(1000);
    tst.run();
  }

  @Test
  public void loadAndExpireRaceNoRefreshNoKeep() {
    loadAndExpireRace(false, false);
  }

  @Test
  public void loadAndExpireRaceNoRefreshKeep() {
    loadAndExpireRace(false, true);
  }

  @Test
  public void loadAndExpireRaceRefreshKeep() {
    loadAndExpireRace(true, true);
  }

}
