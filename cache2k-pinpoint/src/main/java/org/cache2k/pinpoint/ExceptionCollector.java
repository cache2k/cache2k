// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Collects exceptions happening in concurrent threads and propagates
 * them in the main thread. Right now only the first exception is kept.
 * This may be improved to collect all exceptions.
 *
 * @author Jens Wilke
 */
public class ExceptionCollector {

  private final AtomicReference<Throwable> firstException = new AtomicReference<>();
  private final AtomicInteger exceptionCount = new AtomicInteger();

  /**
   * Collect exception or ignore if null.
   */
  public void exception(Throwable t) {
    firstException.compareAndSet(null, t);
    if (t != null) {
      exceptionCount.incrementAndGet();
    }
  }

  /**
   * Execute the runnable and collect exception if thrown
   */
  public void runAndCatch(Runnable r) {
    try {
      r.run();
    } catch (Throwable t) {
      exception(t);
    }
  }

  public void assertNoException() {
    if (firstException.get() != null) {
      throw new AssertionError(
        "No exception expected, " + exceptionCount.get() +
        " exceptions, first one propagated", getFirstException());
    }
  }

  /**
   * Return the first exception that was collected, or null if no exception was collected.
   */
  public Throwable getFirstException() {
    return firstException.get();
  }

  public int getExceptionCount() {
    return exceptionCount.get();
  }

}
