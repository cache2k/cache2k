// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import static org.assertj.core.api.Assertions.assertThat;

import org.cache2k.api.Cache;
import org.cache2k.stress.StressTestingBase;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Random;

/**
 * Tests that we see a value while executing a put.
 */
@Category(SlowTests.class)
public class PutGetConcurrencyStressIT extends StressTestingBase {

  @Test
  public void testPutGet() {
    Cache<Integer, Integer> c = freshCache(null, 1000);
    final int _COUNT = 10;
    Random _random = new Random();
    Runnable _writer = () -> {
      int _offset = _random.nextInt(_COUNT);
      for (int i = 0; i < _COUNT; i++) {
        int idx = (i + _offset) % _COUNT;
        c.put(idx, idx);
      }
    };
    Runnable _observer = () -> {
      for (int i = 0; i < _COUNT; i++) {
        Integer v = c.peek(i);
        assertThat(v).isEqualTo((Integer) i);
      }
    };
    _writer.run(); // initialize first
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(3, _writer);
    tst.addTask(3, _observer);
    tst.run();
  }

  @Test
  public void testReplaceGet() {
    Cache<Integer, Integer> c = freshCache(null, 1000);
    final int _COUNT = 10;
    for (int i = 0; i < _COUNT; i++) {
      c.put(i, i);
    }
    Random _random = new Random();
    Runnable _writer = () -> {
      int _offset = _random.nextInt(_COUNT);
      for (int i = 0; i < _COUNT; i++) {
        int idx = (i + _offset) % _COUNT;
        c.replace(idx, idx);
      }
    };
    Runnable _observer = () -> {
      for (int i = 0; i < _COUNT; i++) {
        Integer v = c.peek(i);
        assertThat(v).isEqualTo((Integer) i);
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(3, _writer);
    tst.addTask(3, _observer);
    tst.run();
  }

  @Test
  public void testPeekAndPutGet() {
    Cache<Integer, Integer> c = freshCache(null, 1000);
    final int _COUNT = 10;
    for (int i = 0; i < _COUNT; i++) {
      c.put(i, i);
    }
    Random _random = new Random();
    Runnable _writer = () -> {
      int _offset = _random.nextInt(_COUNT);
      for (int i = 0; i < _COUNT; i++) {
        int idx = (i + _offset) % _COUNT;
        Integer v = c.peekAndPut(idx, idx);
        assertThat(v).isEqualTo((Integer) idx);
      }
    };
    Runnable _observer = () -> {
      for (int i = 0; i < _COUNT; i++) {
        Integer v = c.peek(i);
        assertThat(v).isEqualTo((Integer) i);
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(3, _writer);
    tst.addTask(3, _observer);
    tst.run();
  }

  @Test
  public void testPeekAndReplaceGet() {
    Cache<Integer, Integer> c = freshCache(null, 1000);
    final int _COUNT = 10;
    for (int i = 0; i < _COUNT; i++) {
      c.put(i, i);
    }
    Random _random = new Random();
    Runnable _writer = () -> {
      int _offset = _random.nextInt(_COUNT);
      for (int i = 0; i < _COUNT; i++) {
        int idx = (i + _offset) % _COUNT;
        Integer v = c.peekAndReplace(idx, idx);
        assertThat(v).isEqualTo((Integer) idx);
      }
    };
    Runnable _observer = () -> {
      for (int i = 0; i < _COUNT; i++) {
        Integer v = c.peek(i);
        assertThat(v).isEqualTo((Integer) i);
      }
    };
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(3, _writer);
    tst.addTask(3, _observer);
    tst.run();
  }

}
