// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * @author Jens Wilke
 */
public class Await {

  private final YieldCpu yieldCpu;

  public Await(YieldCpu yieldCpu) {
    this.yieldCpu = yieldCpu;
  }

  /**
   * Waits with {@link Thread#yield()}, for tests with the real clock that wait for another
   * thread to reach a state.
   */
  public Await() {
    this(Thread::yield);
  }

  /**
   * Wait for the check become true. With the simulated clock {@code sleep(0)} waits
   * until the executors are finished or the clock moves to next scheduled event time.
   * In other words, for the simulated clock after {@code sleep(0)} always something
   * has happened, so the loop execution is efficient, also it looks like a busy waiting
   * loop. For testing with real clocks the {@code sleep(0)} waits and hopefully gives
   * some CPU time to other tasks.
   *
   * <p>The timeout is measured with the wall clock, also when the test runs with a
   * simulated clock. It only stops a test that hangs: the simulated clock jumps to the
   * next event, so a condition may become true far ahead in simulated time. To check that
   * something happens within a time span of the clock under test, use {@link TimeBox}.
   */
  public void await(String description, Duration timeoutDuration, Supplier<Boolean> c) {
    long t = System.currentTimeMillis() + timeoutDuration.toMillis();
    try {
      while (!c.get()) {
        if (System.currentTimeMillis() >= t) {
          throw new TimeoutError(description, timeoutDuration);
        }
        yieldCpu.yield();
      }
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new CaughtInterruptedExceptionError(ex);
    }
  }

  /**
   * Wait for an event the maximum test time.
   */
  public void await(String description, Supplier<Boolean> c) {
    await(description, PinpointParameters.TIMEOUT, c);
  }

  /**
   * Wait for an event the maximum test time
   */
  public void await(Supplier<Boolean> c) {
    await(null, c);
  }

  /**
   * Busy wait with {@link Thread#yield()} until the condition is true. Fails with a
   * {@link TimeoutError} after the maximum test time, instead of hanging the build.
   */
  public static void waitFor(String description, Supplier<Boolean> c) {
    new Await().await(description, c);
  }

  /**
   * Busy wait with {@link Thread#yield()} until the condition is true, see
   * {@link #waitFor(String, Supplier)}.
   */
  public static void waitFor(Supplier<Boolean> c) {
    waitFor(null, c);
  }

  /**
   * {@link CountDownLatch#await()} that fails with a {@link TimeoutError} after the
   * maximum test time, instead of hanging the build.
   */
  public static void awaitLatch(CountDownLatch latch) throws InterruptedException {
    awaitLatch(latch, PinpointParameters.TIMEOUT);
  }

  public static void awaitLatch(CountDownLatch latch, Duration timeout)
    throws InterruptedException {
    if (!latch.await(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
      throw new TimeoutError("Latch count " + latch.getCount(), timeout);
    }
  }

  /**
   * {@link Thread#join()} that fails with a {@link TimeoutError} after the
   * maximum test time, instead of hanging the build.
   */
  public static void joinThread(Thread thread) throws InterruptedException {
    joinThread(thread, PinpointParameters.TIMEOUT);
  }

  public static void joinThread(Thread thread, Duration timeout) throws InterruptedException {
    thread.join(timeout.toMillis());
    if (thread.isAlive()) {
      throw new TimeoutError("Thread " + thread.getName() + " still running", timeout);
    }
  }

  /**
   * {@link Semaphore#acquire()} that fails with a {@link TimeoutError} after the
   * maximum test time, instead of hanging the build.
   */
  public static void acquirePermit(Semaphore semaphore) throws InterruptedException {
    if (!semaphore.tryAcquire(PinpointParameters.TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
      throw new TimeoutError("Semaphore permit", PinpointParameters.TIMEOUT);
    }
  }

  public interface YieldCpu {
    /**
     * Yield or sleep to wait until condition may be satisfied
     */
    void yield() throws InterruptedException;
  }

}
