// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import java.time.Duration;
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
   * Wait for the check become true. With the simulated clock {@code sleep(0)} waits
   * until the executors are finished or the clock moves to next scheduled event time.
   * In other words, for the simulated clock after {@code sleep(0)} always something
   * has happened, so the loop execution is efficient, also it looks like a busy waiting
   * loop. For testing with real clocks the {@code sleep(0)} waits and hopefully gives
   * some CPU time to other tasks.
   */
  // FIXME: measure the timeout with the simulated clock too: the question is whether the
  //   condition became true within the time span of the clock under test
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

  public interface YieldCpu {
    /**
     * Yield or sleep to wait until condition may be satisfied
     */
    void yield() throws InterruptedException;
  }

}
