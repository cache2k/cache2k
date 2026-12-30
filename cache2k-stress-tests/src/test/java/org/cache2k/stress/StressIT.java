// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.stress.StressTestingBase;
import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheEntry;
import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.cache2k.stress.Operations.*;
import static org.cache2k.pinpoint.Await.joinThread;

/**
 * @author Jens Wilke; created: 2014-10-12
 */
@RunWith(Parameterized.class) @Category(SlowTests.class)
public class StressIT extends StressTestingBase {

  static final boolean PRINT_OPS_AFTER_ITERATION = false;

  static long MAX_WAIT_MILLIS = 8000;
  static int ITERATIONS_FACTOR = 1;

  static Pars.Builder pars() { return new Pars.Builder(); }

      /* comment out persistence option 2015-07-20;jw, getting spurious errors here
      ,pars().implementation(LruCache.class).threadCount(1).iterations(12).operationsPerStep(75).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3()).resultHash(ITERATIONS_FACTOR == 1 ? "1una4s4" : null),
      pars().implementation(LruCache.class).threadCount(7).iterations(22).operationsPerStep(234).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3()),
      pars().implementation(ClockProPlusCache.class).threadCount(77).iterations(22).operationsPerStep(234).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3())
      */

      // pars().implementation(LruCache.class).threadCount(1).iterations(22).operationsPerStep(675).keyRange(555).cacheSize(1000).heapSize(127).factory(new OperationFacotry3())

  @Parameterized.Parameters
  public static Collection<Object[]> data() {
    List<Pars.Builder> _parameters = Arrays.asList(
// original with implementation
//          pars().implementation(ClockCache.class).threadCount(5).iterations(22).operationsPerStep(567).keyRange(555).cacheSize(1000).factory(new OperationFacotry2()),
//          pars().implementation(ClockProPlusCache.class).threadCount(5).iterations(22).operationsPerStep(567).keyRange(555).cacheSize(1000).factory(new OperationFacotry2()));
          pars().threadCount(5).iterations(22).operationsPerStep(567).keyRange(555).cacheSize(1000).factory(new OperationFacotry2()),
          pars().threadCount(5).iterations(22).operationsPerStep(567).keyRange(555).cacheSize(1000).factory(new OperationFacotry2()));
    return buildParameterCollection(_parameters);
  }

  static Collection<Object[]> buildParameterCollection(List<Pars.Builder> parameters) {
    List<Object[]> l = new ArrayList<>();
    for (Pars.Builder o : parameters) {
      l.add(new Object[]{o.build()});
    }
    return l;
  }

  Pars pars;

  public StressIT(Pars p) {
    pars = p;
  }

  @Test
  public void test() throws Exception {
    Cache2kBuilder<Integer, Integer> b = builder(Integer.class, Integer.class)
            // .implementationNonPublic(pars.implementation)
            .loader(new IdentIntSource())
            .entryCapacity(pars.cacheSize)
            .eternal(true);
    if (pars.heapSize >= 0) {
    //  b.heapEntryCapacity(pars.heapSize);
    }
    Cache<Integer, Integer> c = b.build();
    // DEBUG log.warn(Thread.currentThread() + " / created cache: " + c.getName(), new Exception());
    OperationFactory f = pars.factory;
    f.init(pars);
    List<Operation> _todo = new ArrayList<>();
    int _succeedCnt = 0;
    for (int i = 0; i < pars.iterations; i++) {
      // keep previous operations that have prevailed
      Iterator<Operation> it = _todo.iterator();
      while (it.hasNext()) {
        Operation op = it.next();
        if (!(op.isMutation() && op.check[0])) {
          it.remove();
        } else {
          op.conflictList.clear();
          op.nonConflictList.clear();
        }
      }
      int _newTodoStartIdx = _todo.size();
      for (int j = 0; j < pars.operationsPerStep; j++) {
        Operation op = f.createOperation();
        op.enter = new int[pars.threadCount];
        op.result = new boolean[pars.threadCount];
        op.check = new boolean[pars.threadCount];
        _todo.add(op);
      }
      Operations.makeCheckLists(_todo);
      CountDownLatch _latch = new CountDownLatch(pars.threadCount);
      DoCheck[] ta = new DoCheck[pars.threadCount];
      int idx = _newTodoStartIdx;
      for (int j = 0; j < pars.threadCount; j++) {
        List<Operation> l = new ArrayList<>();
        int _perThread = pars.operationsPerStep / pars.threadCount + 1;
        for (int k = 0; k < _perThread; k++) {
          if (idx < _todo.size()) {
            l.add(_todo.get(idx++));
          }
        }
        DoCheck dc = new DoCheck();
        dc.todo = l;
        dc.latch = _latch;
        dc.tocheck = _todo;
        dc.cache = c;
        dc.threadIndex = j;
        ta[j] = dc;
        dc.start();
      }
      try {
        for (int j = 0; j < pars.threadCount; j++) {
          joinThread(ta[j]);
          if (ta[j].error != null) {
            AssertionError _assertionError = new AssertionError("no thread exception", ta[j].error);
            throw _assertionError;
          }
        }
        checkConsistentResult(_todo);
        _succeedCnt = checkAll(c, 0, _todo);
        if (DEBUG) {
          System.err.println(_succeedCnt + " of " + _todo.size() + " ops succeeded");
        }
        if (PRINT_OPS_AFTER_ITERATION) {
          printOps(ta, c);
        }
      } catch (AssertionError e) {
        printOps(ta, c);
        throw e;
      }
    }
    int _totalHash = _succeedCnt;
    // we need to sort it first, because iteration of the hash entries has no stable order
    TreeMap<Comparable, Object> _treeMap = new TreeMap<>();
    for (CacheEntry<Integer, Integer> e : c.entries()) {
      _treeMap.put(e.getKey(), e.getValue());
    }
    for (Map.Entry<Comparable, Object> e : _treeMap.entrySet()) {
      _totalHash = _totalHash * 31 + e.getKey().hashCode();
      _totalHash = _totalHash * 31 + e.getValue().hashCode();
    }
    String _resultHash = Long.toString(_totalHash & 0xffffffffL, 36);
    if (pars.resultHash != null) {
      assertThat(_resultHash).isEqualTo(pars.resultHash);
    }
    if (DEBUG) {
      System.err.println("Result hash: " + _resultHash);
    }
  }

  void printOps(DoCheck[] checkThreads, Cache c) {
    PrintStream out = System.err;
    for (DoCheck dc : checkThreads) {
      out.println("Thread: " + dc.threadIndex + " " + dc.index + "/" + dc.todo.size() + " " + (dc.error == null ? "" : dc.error));
      List<Operation> ops = dc.todo;
      Operations.printOps(out, c, ops);
      if (dc.error != null) {
        dc.error.printStackTrace(out);
        out.println();
      }
    }
  }

  abstract static class OperationFactory {
    abstract void init(Pars p);
    abstract Operation createOperation();
  }

  static class DoCheck extends Thread {

    int threadIndex;
    Cache cache;
    CountDownLatch latch;
    List<Operation> todo;
    List<Operation> tocheck;
    Throwable error;
    int index = 0;

    @Override
    public void run() {
      Cache c = cache;
      try {
        try {
          List<Operation> _todo = todo;
          int _size = _todo.size();
          for (index = 0; index < _size; index++) {
            _todo.get(index).perform(c);
          }
        } finally {
          latch.countDown();
        }
        latch.await(MAX_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        // make sure check result is written to mem when thread is finished.
        synchronized (this) {
          Operations.recordCheckState(c, threadIndex, tocheck);
        }
      } catch (Throwable t) {
        error = t;
      }
    }
  }


  static class OperationFacotry1 extends OperationFactory {

    Pars pars;
    Random random;

    void init(Pars pars) {
      this.pars = pars;
      if (pars.randomSeed) {
        random = new Random();
      } else {
        random = new Random(pars.seed);
      }
    }

    @Override
    Operation createOperation() {
      int _maybe = random.nextInt(1000);
      if (_maybe < 500) {
        return
          new Put(
              random.nextInt(pars.keyRange),
              random.nextInt(pars.valueRange));
      }
      if (_maybe < 600) {
        return
          new GetIdent(random.nextInt(pars.keyRange));
      }
      if (_maybe < 700) {
        return
          new Peek(random.nextInt(pars.keyRange));
      }
      return createOperation();
    }

  }

  static class OperationFacotry2 extends OperationFactory {

    Pars pars;
    Random random;

    void init(Pars pars) {
      this.pars = pars;
      if (pars.randomSeed) {
        random = new Random();
      } else {
        random = new Random(pars.seed);
      }
    }

    @Override
    Operation createOperation() {
      int _maybe = random.nextInt(1000);
      if (_maybe < 500) {
        return
          new Put(
              random.nextInt(pars.keyRange),
              random.nextInt(pars.valueRange));
      }
      if (_maybe < 600) {
        return new GetIdent(random.nextInt(pars.keyRange));
      }
      if (_maybe < 700) {
        return new Peek(random.nextInt(pars.keyRange));
      }
      if (_maybe < 800) {
        return new Remove(random.nextInt(pars.keyRange));
      }
      if (_maybe > 998) {
        return
          new Clear();
      }
      return createOperation();
    }

  }

  static class OperationFacotry3 extends OperationFactory {

    Pars pars;
    Random random;

    void init(Pars pars) {
      this.pars = pars;
      if (pars.randomSeed) {
        random = new Random();
      } else {
        random = new Random(pars.seed);
      }
    }

    @Override
    Operation createOperation() {
      int _maybe = random.nextInt(1000);
      if (_maybe < 500) {
        return
          new Put(
              random.nextInt(pars.keyRange),
              random.nextInt(pars.valueRange));
      }
      if (_maybe < 600) {
        return new GetIdent(random.nextInt(pars.keyRange));
      }
      if (_maybe < 700) {
        return new Peek(random.nextInt(pars.keyRange));
      }
      if (_maybe < 800) {
        return new Remove(random.nextInt(pars.keyRange));
      }
      if (_maybe > 998) {
        return
          new Clear();
      }
      return createOperation();
    }

  }

  static class Pars {

    Class<?> implementation;
    OperationFactory factory = new OperationFacotry1();
    boolean randomSeed;
    int cacheSize = 1000;
    int seed = 1802;
    int keyRange = 1000;
    int valueRange = 999;
    int threadCount = 5;
    int operationsPerStep = 1000;
    int iterations = 5;
    int heapSize = -1;
    boolean persistence = false;
    String resultHash = null;

    static class Builder {

      Pars pars = new Pars();

      Pars build() { return pars; }

      Builder factory(OperationFactory f) {
        pars.factory = f; return this;
      }

      Builder seed(int seed) {
        pars.seed = seed; return this;
      }

      Builder keyRange(int v) {
        pars.keyRange = v; return this;
      }

      Builder threadCount(int v) {
        pars.threadCount = v; return this;
      }

      // total number of operations in each step. the total count will be split up and executed by
      // separate threads.
      Builder operationsPerStep(int v) {
        pars.operationsPerStep = v; return this;
      }

      Builder iterations(int v) {
        pars.iterations = v * ITERATIONS_FACTOR; return this;
      }

      Builder cacheSize(int v) {
        pars.cacheSize = v; return this;
      }

      Builder implementation(Class<?> _impl) {
        pars.implementation = _impl; return this;
      }

      Builder persistence(boolean f) {
        pars.persistence = f; return this;
      }

      Builder heapSize(int v) {
        pars.heapSize = v; return this;
      }

      /** if deterministic result is expected, check result against this over all hash */
      Builder resultHash(String s) {
        pars.resultHash = s; return this;
      }

    }

  }

}
