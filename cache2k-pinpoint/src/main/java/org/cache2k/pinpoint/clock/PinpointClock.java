// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint.clock;

/**
 * The clock of a test: tells the time and waits. The real time, or a {@link SimulatedClock}
 * that moves fast.
 *
 * @author Jens Wilke
 * @see org.cache2k.pinpoint.TimeBox
 */
public interface PinpointClock {

  /**
   * The real time in milliseconds, waiting with {@link Thread#sleep(long)}.
   */
  PinpointClock REAL = new PinpointClock() {
    @Override
    public long ticks() {
      return System.currentTimeMillis();
    }

    @Override
    public void sleep(long ticks) throws InterruptedException {
      Thread.sleep(ticks);
    }

    @Override
    public String toString() {
      return "PinpointClock.REAL";
    }
  };

  /**
   * Returns the current time
   */
  long ticks();

  /**
   * Wait for the specified amount of time.
   *
   * <p>The value of 0 means that the thread should pause and other processing should be
   * done. In a simulated clock this waits for concurrent processing and, if no processing is
   * happening, moves the time towards the next event.
   */
  void sleep(long ticks) throws InterruptedException;

}
