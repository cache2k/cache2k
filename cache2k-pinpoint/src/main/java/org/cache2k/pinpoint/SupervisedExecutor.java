// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps track on executed tasks and collects exceptions.
 * When testing we may want to use a thread pool for fast execution of
 * parallel tasks, and want to make sure that these tasks are completed without
 * exception at the end of the test.
 *
 * @author Jens Wilke
 */
public class SupervisedExecutor implements Executor, AutoCloseable {

  private final Executor executor;
  private final ExceptionCollector exceptionCollector = new ExceptionCollector();
  private final AtomicInteger notYetFinished = new AtomicInteger();
  private final Semaphore allFinished = new Semaphore(1);
  private final Duration timeout;

  public SupervisedExecutor(Executor executor) {
    this(executor, PinpointParameters.TIMEOUT);
  }

  public SupervisedExecutor(Executor executor, Duration timeout) {
    this.executor = executor;
    this.timeout = timeout;
  }

  @Override
  public void execute(Runnable command) {
    if (notYetFinished.incrementAndGet() == 1) {
      acquire(allFinished);
    }
    executor.execute(() -> {
      try {
        command.run();
      } catch (Throwable t) {
        exceptionCollector.exception(t);
      } finally {
        if (notYetFinished.decrementAndGet() == 0) {
          allFinished.release();
        }
      }
    });
  }

  /**
   * Wait for all executed tasks to finish and propagate exceptions.
   */
  public void join() {
    acquire(allFinished);
    allFinished.release();
    exceptionCollector.assertNoException();
  }

  void acquire(Semaphore semaphore) {
    acquireOrTimeout(semaphore, timeout);
  }

  static void acquireOrTimeout(Semaphore semaphore, Duration timeout) {
    try {
      boolean gotPermit = semaphore.tryAcquire(timeout.toMillis(), TimeUnit.MILLISECONDS);
      if (!gotPermit) {
        throw new TimeoutError(timeout);
      }
    } catch (InterruptedException e) {
      // since we throw another exception, don't set interruptions status here
      throw new CaughtInterruptedExceptionError(e);
    }
  }

  /**
   * Alias to join to use it with try with resources.
   */
  @Override
  public void close() {
    join();
  }

}
