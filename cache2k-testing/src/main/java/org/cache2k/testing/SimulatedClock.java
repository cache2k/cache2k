// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testing;

import org.cache2k.api.operation.Scheduler;
import org.cache2k.api.operation.TimeReference;

import java.time.Duration;
import java.time.Instant;

/**
 * The simulated clock of pinpoint as time reference and scheduler of a cache. The ticks are
 * milliseconds.
 *
 * @author Jens Wilke
 */
public class SimulatedClock extends org.cache2k.pinpoint.clock.SimulatedClock
  implements TimeReference, Scheduler {

  public SimulatedClock(boolean deterministic, long initialTicks) {
    super(deterministic, initialTicks);
  }

  public SimulatedClock(long initialTicks) {
    super(initialTicks);
  }

  public SimulatedClock() {
  }

  @Override
  public long ticksToMillisCeiling(long ticks) {
    return ticks;
  }

  @Override
  public long toTicks(Duration v) {
    return v.toMillis();
  }

  @Override
  public Instant ticksToInstant(long ticks) {
    return Instant.ofEpochMilli(ticks);
  }

}
