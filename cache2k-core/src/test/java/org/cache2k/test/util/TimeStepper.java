// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.util;

import org.cache2k.pinpoint.clock.PinpointClock;
import org.cache2k.pinpoint.TimeBox;
import org.cache2k.test.core.TestingParameters;

/**
 * @author Jens Wilke
 */
public class TimeStepper {

  private final PinpointClock clock;

  public TimeStepper(PinpointClock clock) {
    this.clock = clock;
  }

  /**
   * Wait for the check become true. With the simulated clock {@code sleep(0)} waits
   * until the executors are finished or the clock moves to next scheduled event time.
   * In other words, for the simulated clock after {@code sleep(0)} always something
   * has happened, so the loop execution is efficient, also it looks like a busy waiting
   * loop. For testing with real clocks the {@code sleep(0)} waits and hopefully gives
   * some CPU time to other tasks.
   */
  public void await(String description, long timeoutMillis, Condition c) {
    if (c.check()) {
      return;
    }
    long t0 = clock.ticks();
    try {
      do {
        if (t0 + timeoutMillis < clock.ticks()) {
          if (description != null) {
            throw new TimeoutException("waiting for " + timeoutMillis + " milliseconds for event '" + description + "'");
          } else {
            throw new TimeoutException("waiting for " + timeoutMillis + " milliseconds");
          }
        }
        clock.sleep(0);
      } while (!c.check());
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new RuntimeException(ex);
    }
  }

  public void await(long timeoutMillis, Condition c) {
    await(null, timeoutMillis, c);
  }

  /**
   * Wait for an event the maximum test time.
   */
  public void await(String description, Condition c) {
    await(description, TestingParameters.MAX_FINISH_WAIT_MILLIS, c);
  }

  /**
   * Wait for an event the maximum test time, as defined at {@link TestingParameters#MAX_FINISH_WAIT_MILLIS}
   */
  public void await(Condition c) {
    await(null, TestingParameters.MAX_FINISH_WAIT_MILLIS, c);
  }

  /**
   * Never make this an assertion error, because we do not want the
   * timeout being suppressed at {@link TimeBox#expectMaybe(Runnable)}
   */
  static class TimeoutException extends RuntimeException {
    TimeoutException(String message) {
      super(message);
    }
  }

}
