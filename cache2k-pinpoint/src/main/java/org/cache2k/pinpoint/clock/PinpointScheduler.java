// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint.clock;

import java.util.concurrent.Executor;

/**
 * A thin scheduler: run a task after a delay, or as soon as possible. Served by the
 * {@link SimulatedClock}, in simulated time.
 *
 * @author Jens Wilke
 */
public interface PinpointScheduler extends Executor {

  /**
   * Run the task after the delay.
   */
  void schedule(Runnable task, long delayMillis);

  /**
   * Run the task as soon as possible.
   */
  @Override
  void execute(Runnable task);

}
