// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.event.CacheEntryCreatedListener;
import org.cache2k.api.io.AsyncCacheLoader;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.pinpoint.Await.awaitLatch;
import static org.cache2k.pinpoint.Await.joinThread;
import static org.cache2k.pinpoint.Await.waitFor;

/**
 * An operation that waits for a concurrent processing of the entry is not aborted by an
 * interrupt: it continues to wait, completes, and sets the interrupt flag again.
 */
@Category(FastTests.class)
public class InterruptWhileWaitingTest extends TestingBase {

  /**
   * Waiting for a load in the heap cache, {@link Entry#waitForProcessing()}.
   */
  @Test
  public void heapCache_getWaitsForLoad() throws Exception {
    CountDownLatch loading = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Cache<Integer, Integer> c = builder()
      .loader(key -> {
        loading.countDown();
        awaitLatch(release);
        return key;
      })
      .build();
    Thread load = new Thread(() -> c.get(1));
    load.start();
    awaitLatch(loading);
    Outcome outcome = interruptWhileWaiting(() -> c.get(1), release);
    joinThread(load);
    assertThat(outcome.result).isEqualTo(1);
    assertThat(outcome.interrupted).isTrue();
  }

  /**
   * A put waits for a locked entry, which is not a load that the put can neutralise,
   * {@link Entry#waitForProcessingOrNeutralizeLoad()}.
   */
  @Test
  public void heapCache_putWaitsForLockedEntry() throws Exception {
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Cache<Integer, Integer> c = builder().build();
    Thread invoke = new Thread(() -> c.invoke(1, entry -> {
      entry.lock();
      locked.countDown();
      awaitLatch(release);
      entry.setValue(1);
      return null;
    }));
    invoke.start();
    awaitLatch(locked);
    Outcome outcome = interruptWhileWaiting(() -> { c.put(1, 2); return null; }, release);
    joinThread(invoke);
    assertThat(outcome.interrupted).isTrue();
    assertThat(c.peek(1)).isEqualTo(2);
  }

  /**
   * A synchronous get waits for the completion of the async loader it started,
   * {@code EntryAction.asyncExecutionStartedWaitIfSynchronousCall}.
   */
  @Test
  public void wiredCache_getWaitsForAsyncLoad() throws Exception {
    AtomicReference<AsyncCacheLoader.Callback<Integer>> callback = new AtomicReference<>();
    CountDownLatch release = new CountDownLatch(1);
    Cache<Integer, Integer> c = builder()
      .loader((AsyncCacheLoader<Integer, Integer>) (key, context, cb) -> callback.set(cb))
      .build();
    Thread completer = new Thread(() -> {
      try {
        awaitLatch(release);
      } catch (InterruptedException ex) {
        throw new AssertionError(ex);
      }
      callback.get().onLoadSuccess(1);
    });
    completer.start();
    Outcome outcome = interruptWhileWaiting(() -> c.get(1), release, () -> callback.get() != null);
    joinThread(completer);
    assertThat(outcome.result).isEqualTo(1);
    assertThat(outcome.interrupted).isTrue();
  }

  /**
   * The concurrent loads of {@code getAll} in the wired cache wait for completion with a
   * latch. An interrupt aborts the operation with a {@link CacheOperationInterruptedException}.
   */
  @Test
  public void wiredCache_getAllInterrupted() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    Cache<Integer, Integer> c = builder()
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { })
      .loader(key -> {
        awaitLatch(release);
        return key;
      })
      .build();
    AtomicReference<Throwable> exception = new AtomicReference<>();
    AtomicBoolean interrupted = new AtomicBoolean();
    Thread t = new Thread(() -> {
      try {
        c.getAll(Arrays.asList(1, 2));
      } catch (Throwable ex) {
        exception.set(ex);
      }
      interrupted.set(Thread.currentThread().isInterrupted());
    });
    t.start();
    waitFor("getAll waits for the loads", () -> {
      assertThat(t.isAlive()).isTrue();
      return t.getState() == Thread.State.WAITING;
    });
    t.interrupt();
    joinThread(t);
    release.countDown();
    assertThat(exception.get()).isInstanceOf(CacheOperationInterruptedException.class);
    assertThat(interrupted.get()).isTrue();
    waitFor("loads complete", () -> c.peek(1) != null && c.peek(2) != null);
  }

  static class Outcome {
    Object result;
    boolean interrupted;
  }

  private static Outcome interruptWhileWaiting(Supplier<Object> operation,
                                               CountDownLatch release) throws Exception {
    return interruptWhileWaiting(operation, release, () -> true);
  }

  /**
   * Run the operation in a thread, interrupt it when it waits, and release the concurrent
   * processing after the thread has seen the interrupt and waits again: an interrupt flag
   * that is set means the {@link InterruptedException} was not thrown yet.
   */
  private static Outcome interruptWhileWaiting(Supplier<Object> operation,
                                               CountDownLatch release,
                                               Supplier<Boolean> ready) throws Exception {
    Outcome outcome = new Outcome();
    Thread t = new Thread(() -> {
      outcome.result = operation.get();
      outcome.interrupted = Thread.currentThread().isInterrupted();
    });
    t.start();
    waitFor("operation waits", () -> {
      assertThat(t.isAlive()).isTrue();
      return ready.get() && t.getState() == Thread.State.WAITING;
    });
    t.interrupt();
    waitFor("interrupt seen, waits again", () -> {
      assertThat(t.isAlive()).isTrue();
      return !t.isInterrupted() && t.getState() == Thread.State.WAITING;
    });
    release.countDown();
    joinThread(t);
    return outcome;
  }

}
