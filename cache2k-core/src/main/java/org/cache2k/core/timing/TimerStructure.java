// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

/**
 * Interface of the timer task data structure.
 *
 * <p>The interface allows different implementations for timer data structures, like
 * tree, heap oder timer wheels. The interface is not 100% abstracted, since
 * the implementation makes use of TimerTask internals (prev and next pointers).
 *
 * <p>The timer data structure is not supposed to be thread safe, it is called with
 * proper locking from the timer code.
 *
 * @author Jens Wilke
 */
public interface TimerStructure {

  /**
   * Insert task. Scheduling might be not possible if tasks for the requested
   * time have already be run.
   *
   * @return 0, if time is already in the past. Or a positive value
   *         indicating the execution time of the timer slot
   */
  long schedule(TimerTask task, long time);

  /**
   * Cancel all tasks
   */
  void cancelAll();

  /**
   * Return a task that is supposed to execute at the given time or earlier.
   * This also moves the clock hand of the timer structure.
   *
   * <p>It may rarely happen that a subsequent method call has an earlier
   * time, in case the operating system schedule delays a thread until the
   * next scheduler event happens.
   *
   * @return a task or null, if no more tasks are scheduled for the given time
   */
  TimerTask removeNextToRun(long time);

  /**
   * Time of next run, or MAX_VALUE if no more tasks are scheduled
   */
  long nextRun();

}
