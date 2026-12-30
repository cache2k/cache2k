// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.core.internal.NeedsClose;

/**
 * Timer for triggering expiry or refresh.
 *
 * @author Jens Wilke
 */
public interface Timer extends NeedsClose {

  /**
   * Schedule the specified timer task for execution at the specified
   * time, in milliseconds. If the execution time is reached already
   * the task is executed immediately in a separate thread.
   *
   * @param time the time when the task should be run. must be positive or 0.
   *             The value {@value Long#MAX_VALUE} is illegal since this would
   *             represent eternal timer and does not need to be scheduled.
   */
  void schedule(TimerTask task, long time);

  /**
   * Cancel the timer task.
   */
  void cancel(TimerTask t);

  /**
   * Terminates all timer tasks currently pending. This does not mark the timer tasks
   * as cancelled, just drops all tasks from the timer data structure.
   */
  void cancelAll();

  /**
   * The lag time tasks may lag behind.
   */
  long getLagTicks();

}
