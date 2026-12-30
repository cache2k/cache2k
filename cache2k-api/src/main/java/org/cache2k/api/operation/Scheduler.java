// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.operation;

import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * Scheduler to run timer tasks, e.g. for expiry and refresh.
 * A cache with expiry typically inserts one task in the scheduler
 * to execute pending expiry or refresh jobs. A task is usually not
 * executed more often then one second per cache
 * {@link org.cache2k.api.Cache2kBuilder#timerLag(long, TimeUnit)} ). Per task execution all
 * pending actions per cache are processed. The execution of tasks should run
 * on a different executor to improve scalability when many caches with expiry run
 * in one runtime.
 *
 * <p>An instance may implement {@link AutoCloseable} if resources need to be cleaned up.
 *
 * @author Jens Wilke
 */
public interface Scheduler extends Executor {

  /**
   * Schedule the task to be run after a given delay. This uses always millisecond
   * resolution. A negative or zero duration means immediate execution is requested.
   *
   * @throws java.util.concurrent.RejectedExecutionException if scheduler was closed
   */
  void schedule(Runnable runnable, long delayMillis);

  /**
   * Run a task immediately, usually via the common ForkJoinPool.
   * This is used for tasks that are due in the past and should
   * execute as soon as possible. This is intended to run on the
   * same executor then the scheduled tasks.
   */
  @Override
  void execute(Runnable command);

}
