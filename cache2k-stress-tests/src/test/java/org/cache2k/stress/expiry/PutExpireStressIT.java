// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress.expiry;

import org.cache2k.api.Cache;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.stress.StressTestingBase;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.HashSet;
import java.util.Set;

/**
 * Stress test for expiry and put happening exactly at the same time.
 * After the put it must be ensured that the expiry has no effect and is not
 * executed any more. Also tested with a refresh, meaning that after put
 * the refresh operation is stopped.
 *
 * <p>Strategy: Insert a set of keys in a timespan similar to the expiry time,
 * put the same set of keys again, check whether all keys are present. For the
 * second put we set the expiry to eternal.
 *
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class PutExpireStressIT extends StressTestingBase {

  @Test
  public void putAndExpireSharp() {
    putAndExpireRace(true, false);
  }

  @Test
  public void putAndExpire() {
    putAndExpireRace(false, false);
  }

  @Test
  public void putAndExpireRefresh() {
    putAndExpireRace(false, true);
  }

  public void putAndExpireRace(boolean sharp, boolean refresh) {
    final long expiryMillis = 1;
    Cache<String, Integer> c = builder(String.class, Integer.class)
      .setup(rb -> { if (refresh) { rb.refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT); } })
      .refreshExecutor(SHARED_EXECUTOR)
      .keepDataAfterExpired(false)
      .loader((key, startTime, currentEntry) -> {
        return currentEntry.getValue();
      })
      .expiryPolicy((key, value, loadTime, currentEntry) ->
        { if (value > 0) {
            return ExpiryTimeValues.ETERNAL;
          } else {
            return loadTime + expiryMillis;
          }
        })
      .sharpExpiry(sharp)
      .entryCapacity(Long.MAX_VALUE)
      .build();
    ThreadingStressTester tst = new ThreadingStressTester();
    Runnable doublePut = () -> {
      int hashCode = Thread.currentThread().hashCode();
      Set<String> keys = new HashSet<>();
      int cnt = 0;
      long t0 = ticks();
      while (ticks() < t0 + expiryMillis * 3) {
        for (int i = 0; i < 20; i++) {
          // include hashCode of runnable, so it works in multiple threads
          String key = hashCode + "-" + (cnt++);
          keys.add(key);
          c.put(key, 0);
        }
      }
      // new 20201202, produce more expiry events
      for (String key : keys) {
        c.put(key, 0);
      }
      for (String key : keys) {
        c.put(key, 1);
      }
    };
    tst.addTask(2, doublePut);
    tst.setTestTimeMillis(1000);
    tst.run();
    // System.err.println(getCache());
  }

  @Test
  public void putAndExpireRace2() {
    boolean refresh = false;
    boolean sharp = false;
    final long expiryMillis = 1;
    Cache<String, Integer> c = builder(String.class, Integer.class)
      .setup(rb -> { if (refresh) { rb.refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT); } })
      .refreshExecutor(SHARED_EXECUTOR)
      .keepDataAfterExpired(false)
      .loader((key, startTime, currentEntry) -> {
        return currentEntry.getValue();
      })
      .expiryPolicy((key, value, loadTime, currentEntry) -> {
        if (value == 2) {
          return ExpiryTimeValues.NOW;
        } else if (value > 0) {
          return ExpiryTimeValues.ETERNAL;
        } else {
         return loadTime + expiryMillis;
        }
      })
      .sharpExpiry(sharp)
      .entryCapacity(Long.MAX_VALUE)
      .build();
    ThreadingStressTester tst = new ThreadingStressTester();
    Runnable doublePut = () -> {
      int hashCode = Thread.currentThread().hashCode();
      Set<String> keys = new HashSet<>();
      int cnt = 0;
      long t0 = ticks();
      while (ticks() < t0 + expiryMillis * 3) {
        for (int i = 0; i < 20; i++) {
          // include hashCode of runnable, so it works in multiple threads
          String key = hashCode + "-" + (cnt++);
          keys.add(key);
          c.put(key, 0);
        }
      }
      //
      for (String key : keys) {
        c.put(key, 2);
      }
      // new 20201202, produce more expiry events
      for (String key : keys) {
        c.put(key, 1);
      }
    };
    tst.addTask(2, doublePut);
    tst.setTestTimeMillis(1000);
    tst.run();
    // System.err.println(getCache());
  }


}
