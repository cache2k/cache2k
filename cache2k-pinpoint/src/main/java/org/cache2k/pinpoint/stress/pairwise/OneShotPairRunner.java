// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint.stress.pairwise;

import org.cache2k.pinpoint.Await;

import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs the actors in two different thread and synchronises the start
 * of the actors.
 *
 * @author Jens Wilke
 */
class OneShotPairRunner<R1, R2> {

  /** Spins without yielding, the actors run on the other cores */
  private static final Await BUSY_WAIT = new Await(() -> { });

  private final ActorPair<R1, R2> actorPair;
  private final AtomicReference<R1> result1 = new AtomicReference<>();
  private final AtomicReference<R2> result2 = new AtomicReference<>();
  private final AtomicReference<Throwable> exception1 = new AtomicReference<>();
  private final AtomicReference<Throwable> exception2 = new AtomicReference<>();
  private final AtomicReference<Throwable> observerException = new AtomicReference<>();
  private final AtomicInteger finishLatch = new AtomicInteger();

  OneShotPairRunner(ActorPair<R1, R2> actorPair) {
    this.actorPair = actorPair;
  }

  public void run(Executor executor) throws InterruptedException {
    actorPair.setup();
    exception1.set(null);
    exception2.set(null);
    boolean observerPresent = observerPresent(actorPair.getClass());
    finishLatch.set(observerPresent ? 3 : 2);
    CountDownLatch startLatch = new CountDownLatch(finishLatch.get());
    Runnable r1 = () -> {
      try {
        startLatch.countDown();
        Await.awaitLatch(startLatch);
        result1.set(actorPair.actor1());
      } catch (Throwable t) {
        exception1.set(t);
      } finally {
        finishLatch.decrementAndGet();
      }
    };
    Runnable r2 = () -> {
      try {
        startLatch.countDown();
        Await.awaitLatch(startLatch);
        result2.set(actorPair.actor2());
      } catch (Throwable t) {
        exception2.set(t);
      } finally {
        finishLatch.decrementAndGet();
      }
    };
    if (observerPresent) {
      Runnable r3 = () -> {
        try {
          startLatch.countDown();
          Await.awaitLatch(startLatch);
          actorPair.observe();
        } catch (Throwable t) {
          observerException.set(t);
        } finally {
          finishLatch.decrementAndGet();
        }
      };
      executor.execute(r3);
    }
    // shuffle start order
    if ((this.hashCode() & 1) == 0) {
      Runnable tmp = r1; r1 = r2; r2 = tmp;
    }
    executor.execute(r1);
    executor.execute(r2);
    // busy wait until actors finish. we don't want that the CPU is scheduled away.
    BUSY_WAIT.await("actors finished", () -> finishLatch.get() == 0);
    if (exception1.get() != null) {
      throw new ActorException(exception1.get());
    }
    if (exception2.get() != null) {
      throw new ActorException(exception2.get());
    }
    if (observerException.get() != null) {
      throw new ObserverException(observerException.get());
    }
    actorPair.check(result1.get(), result2.get());
  }

  static boolean observerPresent(Class<?> clazz) {
    try {
      Method m = clazz.getMethod("observe");
      return ! m.getDeclaringClass().equals(ActorPair.class);
    } catch (NoSuchMethodException e) {
      return false;
    }
  }

  static class ActorException extends AssertionError {

    ActorException(Throwable cause) {
      super(cause);
    }

  }

  static class ObserverException extends AssertionError {

    ObserverException(Throwable cause) {
      super(cause);
    }

  }

}
