// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import net.jcip.annotations.NotThreadSafe;
import org.cache2k.stress.StressTestingBase;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.api.Cache;
import org.cache2k.api.CacheEntry;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static java.lang.Long.MAX_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.stress.StressTestingBase.MAX_FINISH_WAIT_MILLIS;

import java.util.BitSet;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stress test for the iterator.
 * Marked as not thread safe, since this test is multi threaded by itself.
 *
 * @author Jens Wilke
 */
@Category(SlowTests.class) @NotThreadSafe
public class IteratorStressIT extends StressTestingBase {

  void iterateAndReturnSetBitForIncludedKeyValue(Cache<CollapsedInteger, Integer> c, BitSet s) {
    s.clear();
    for (CacheEntry<CollapsedInteger, Integer> e : c.entries()) {
      int v = e.getValue();
      assertThat(s.get(v))
        .as("not yet seen")
        .isFalse();
      s.set(v);
    }
  }

  /**
   * Runtime: 14sec on HiKey
   */
  @Test
  public void testWithInserts() {
    final int _COUNT = 100000;
    Cache<CollapsedInteger, Integer> c =
      freshCache(CollapsedInteger.class, Integer.class, null, MAX_VALUE, -1);
    AtomicInteger _counter = new AtomicInteger(0);
    AtomicInteger _iterationCount = new AtomicInteger(0);
    Runnable _inserter = () -> {
      for (int i = _counter.get(); i < _COUNT; i = _counter.incrementAndGet()) {
        c.put(new CollapsedInteger(i), i);
      }
    };
    Runnable _iterateAndCheck = () -> {
      BitSet s = new BitSet();
      int _insertedYet;
      while ((_insertedYet = _counter.get()) < _COUNT) {
        iterateAndReturnSetBitForIncludedKeyValue(c, s);
        int _iteratedCompleteUntilExclusive = s.nextClearBit(0);
        assertThat(_iteratedCompleteUntilExclusive).isGreaterThanOrEqualTo(_insertedYet);
        // DEBUG System.err.println(_iteratedCompleteUntilExclusive);
        _iterationCount.incrementAndGet();
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.setOneShotMode(true);
    tst.addTask(_inserter);
    tst.addTask(3, _iterateAndCheck);
    tst.setOneShotTimeoutMillis(MAX_FINISH_WAIT_MILLIS * 10);
    tst.run();
    // assertThat(_iterationCount.get(), greaterThan(0));
    assertThat(getInfo().getPutCount()).isEqualTo(_COUNT);
    assertThat(_iterationCount.get())
      .as("At least one iterator call (may be flaky)")
      .isGreaterThan(0);
  }


  /**
   * Runtime: 23sec on HiKey
   */
  @Test
  public void testWithInsertsAndRemove() {
    final int _WINDOW_SIZE = 1000;
    final int _COUNT = 1000000;

    Cache<CollapsedInteger, Integer> c =
      freshCache(CollapsedInteger.class, Integer.class, null, MAX_VALUE, -1);
    AtomicInteger _counter = new AtomicInteger(0);
    AtomicInteger _lowExclusive = new AtomicInteger(-2);
    AtomicInteger _iterationCount = new AtomicInteger(0);
    Runnable _inserter = () -> {
      try {
        for (int i = _counter.get(); i < _COUNT; i = _counter.incrementAndGet()) {
          c.put(new CollapsedInteger(i), i);
          if (i == 0) {
            _lowExclusive.set(-1);
          }
          int _lowValue = i - _WINDOW_SIZE;
          if (_lowValue >= 0) {
            c.remove(new CollapsedInteger(_lowValue));
            _lowExclusive.set(_lowValue);
          }
        }
      } catch (Throwable e) {
        e.printStackTrace();
      }
    };
    Runnable _iterateAndCheck = () -> {
      BitSet s = new BitSet();
      int _highestInsertedExclusive;
      while ((_highestInsertedExclusive = _counter.get()) < _COUNT) {
        int _lowestInsertedValueExclusive = _lowExclusive.get();
        iterateAndReturnSetBitForIncludedKeyValue(c, s);
        int _highestInsertedAfterIteration = _counter.get();
        int _lowestIterated = s.nextSetBit(0);
        assertThat(_lowestIterated)
          .as("lowestIterated >= _lowestInserted")
          .isGreaterThan(_lowestInsertedValueExclusive);
        int _highestIterated = s.length() - 1;
        if (_lowestInsertedValueExclusive > 0) {
          // test whether the returned values is more then 1000? no, because it is not
          // guaranteed that we see removes and inserts weighted
          // DEBUG System.err.println(Thread.currentThread().getName() + " values: " + s.cardinality());
        }
        // System.out.println("highestIterated=" + +_highestIterated + ", highestInserted=" + (_highestInsertedExclusive - 1));
        assertThat(_highestIterated)
          .as("highestIterated >= highestInserted")
          .isGreaterThanOrEqualTo(_highestInsertedExclusive - 1);
        assertThat(_highestIterated).isLessThanOrEqualTo(_highestInsertedAfterIteration);
        // DEBUG System.err.println(Thread.currentThread().getName() + ": " +
        //  _lowestInsertedValueExlusive + "/" + _highestInsertedExclusive + "/" + _highestInsertedExclusiveAfterIteration + " => " +
        //  _lowestIterated + "/" + _highestIterated);
        _iterationCount.incrementAndGet();
      }
      // DEBUG System.err.println(Thread.currentThread().getName() + " finished");
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.setOneShotMode(true);
    tst.addTask(_inserter);
    tst.addTask(3, _iterateAndCheck);
    tst.setOneShotTimeoutMillis(MAX_FINISH_WAIT_MILLIS * 10);
    tst.run();
    assertThat(_iterationCount.get())
      .as("At least one iterator call (may be flaky)")
      .isGreaterThan(0);
    BitSet s = new BitSet();
    int _highestInsertedExclusive = _counter.get();
    assertThat(_COUNT).isEqualTo(_highestInsertedExclusive);
    iterateAndReturnSetBitForIncludedKeyValue(c, s);
    int _lowestIterated = s.nextSetBit(0);
    assertThat(_highestInsertedExclusive - _WINDOW_SIZE).isEqualTo(_lowestIterated);
  }

  /**
   * Wraps an int with a bad hash code implementation to
   * enforce some collisions.
   */
  static final class CollapsedInteger {

    static final int MODULO = 221;
    final int value;

    public CollapsedInteger(int _value) {
      value = _value;
    }

    public int getValue() { return value; }

    @Override
    public boolean equals(Object o) {
      if (this == o) return true;
      if (o == null || getClass() != o.getClass()) return false;
      CollapsedInteger _that = (CollapsedInteger) o;
      return value == _that.value;
    }

    @Override
    public int hashCode() {
      return value % MODULO;
    }

  }

}
