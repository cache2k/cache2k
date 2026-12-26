// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.cache2k.pinpoint.clock.PinpointClock;
import java.util.Date;
import java.util.function.Supplier;

/**
 * Execute a piece of work and assertions. The assertions are only
 * respected if everything happens in a given time box.
 *
 * @author Jens Wilke
 */
public class TimeBox {

  private final PinpointClock clock;
  private final long startTime;
  private final long timeBox;

  /**
   * A time box from now on. {@link #awaitMaybe} waits with {@code sleep(0)} of the clock, so a
   * simulated clock moves while waiting.
   */
  public TimeBox(PinpointClock clock, long timeBox) {
    this.clock = clock;
    startTime = clock.ticks();
    this.timeBox = timeBox;
  }

  /**
   * Always executes the runnable. This method serves the purpose to make the
   * code look more fluent.
   */
  public TimeBox perform(Runnable r) {
    r.run();
    return this;
  }

  /**
   * Wait for a state that only lasts a while, e.g. a value that expires after the time box.
   * Returns this box when the condition holds. If the box is over first, the state may be gone
   * already and nothing can be expected: the returned box skips {@code awaitMaybe} and
   * {@code expectMaybe}.
   *
   * @param description what is waited for, for reading the test
   */
  public TimeBox awaitMaybe(String description, Supplier<Boolean> condition) {
    try {
      while (!condition.get()) {
        if (clock.ticks() - startTime >= timeBox) {
          return new Inconclusive(clock);
        }
        clock.sleep(0);
      }
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new CaughtInterruptedExceptionError(ex);
    }
    return this;
  }

  /**
   * Execute the runnable. AssertionErrors will be suppressed if the execution
   * is not happening within the given time box.
   */
  public Chain expectMaybe(Runnable r) {
    AssertionError failedAssertion = null;
    try {
      r.run();
    } catch (TimeoutError ex) {
      // do not mask timeout
      throw ex;
    } catch (AssertionError ex) {
      failedAssertion = ex;
    }
    long now = clock.ticks();
    long delta = now - startTime;
    boolean withinTimeBox = delta < timeBox;
    if (!withinTimeBox) {
      // execution failed to stay within time box, cannot assume anything
      return new Noop();
    }
    if (failedAssertion != null) {
      throw new PropagateAssertionError(startTime, delta, failedAssertion);
    }
    return new Chain();
  }

  public class Chain {

    /**
     * Span new time box, if previous time box was met and no exception occurred.
     */
    public TimeBox within(long timeBox) {
      return new TimeBox(clock, timeBox);
    }

  }

  /**
   * The box was over before a state appeared that {@link #awaitMaybe} waited for: nothing
   * further is expected.
   */
  private class Inconclusive extends TimeBox {

    Inconclusive(PinpointClock clock) {
      super(clock, 0);
    }

    @Override
    public TimeBox perform(Runnable r) {
      return this;
    }

    @Override
    public TimeBox awaitMaybe(String description, Supplier<Boolean> condition) {
      return this;
    }

    @Override
    public Chain expectMaybe(Runnable r) {
      return new Noop();
    }
  }

  private class Noop extends Chain {

    @Override
    public TimeBox within(long timeBox) {
      return new TimeBox(clock, 0) {
        @Override
        public TimeBox perform(Runnable r) {
          return this;
        }

        @Override
        public Chain expectMaybe(Runnable r) {
          return Noop.this;
        }
      };
    }
  }

  public static class PropagateAssertionError extends AssertionError {

    public PropagateAssertionError(long startTime, long delta, Throwable cause) {
      super("Assertion failed at start time " + (new Date(startTime)) + " after " +  delta + "ms", cause);
    }

  }

}
