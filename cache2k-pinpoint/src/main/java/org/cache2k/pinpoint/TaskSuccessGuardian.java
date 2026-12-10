// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import java.time.Duration;
import java.util.concurrent.Semaphore;

/**
 * Collect exceptions or set final success for tasks running in concurrent threads.
 *
 * @author Jens Wilke
 */
public class TaskSuccessGuardian {

  private final Semaphore completed = new Semaphore(0);
  private final ExceptionCollector collector = new ExceptionCollector();
  private final Duration timeout;

  public TaskSuccessGuardian() {
    this(PinpointParameters.TIMEOUT);
  }

  public TaskSuccessGuardian(Duration timeout) {
    this.timeout = timeout;
  }

  public void completedWithException(Throwable t) { collector.exception(t); completed.release(); }
  public void completedWithSuccess() { completed.release(); }
  public void awaitCompletionAndAssertSuccess() {
    SupervisedExecutor.acquireOrTimeout(completed, timeout);
    collector.assertNoException();
  }
  public void executeGuarded(ExceptionalRunnable runnable) {
    try {
      runnable.run();
      completedWithSuccess();
    } catch (Throwable ex) {
      completedWithException(ex);
    }
  }

  @FunctionalInterface
  public interface ExceptionalRunnable {
    void run() throws Exception;
  }

}
