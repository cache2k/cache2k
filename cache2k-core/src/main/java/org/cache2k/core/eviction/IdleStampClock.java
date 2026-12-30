// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.operation.TimeReference;

/**
 * Time for the idle stamp of an entry: the time of its last idle scan or its insert, in steps
 * of {@link #STEPS_PER_ROUND} per idle scan time. Only the lower {@link #BITS} bits are kept,
 * see {@link org.cache2k.core.Entry#setIdleStamp(int)}. The idle scan passes the stamp for
 * inserts to the eviction at each wakeup, at least once per step, see
 * {@link Eviction#updateIdleScanClock(int)}, so an insert does not read the clock.
 *
 * @author Jens Wilke
 * @see IdleScan
 */
public final class IdleStampClock {

  /**
   * Resolution of the idle stamp. An entry is due when its stamp is more than this number of
   * steps old, which is more than one idle scan time. A wakeup of the idle scan at least every
   * step scans it before about 1.1 idle scan times.
   */
  public static final int STEPS_PER_ROUND = 16;
  /**
   * Bits of the stamp kept in the entry. The stamp wraps after 64 idle scan times, then an
   * entry that was not scanned for so long looks fresh and stays up to one idle scan time
   * longer.
   */
  public static final int BITS = 10;
  /** Mask and max value of a stamp */
  public static final int MASK = (1 << BITS) - 1;

  private final TimeReference clock;
  private final long roundTicks;

  /**
   * @param roundTicks the idle scan time in ticks
   */
  public IdleStampClock(TimeReference clock, long roundTicks) {
    assert roundTicks > 0;
    this.clock = clock;
    this.roundTicks = roundTicks;
  }

  /**
   * Time in steps of {@link #STEPS_PER_ROUND} per idle scan time, also when the idle scan
   * time has fewer ticks.
   */
  public int stamp(long ticks) {
    return (int) (ticks * STEPS_PER_ROUND / roundTicks) & MASK;
  }

  /**
   * The stamp for inserts until the next wakeup. Rounded up, the next wakeup is at most one
   * step later, so an insert stays at least one idle scan time.
   */
  public int insertStamp(long ticks) {
    return (stamp(ticks) + 1) & MASK;
  }

  /**
   * The stamp is more than one idle scan time older than {@code now}.
   */
  public static boolean isDue(int now, int stamp) {
    return ((now - stamp) & MASK) > STEPS_PER_ROUND;
  }

  public TimeReference getClock() {
    return clock;
  }

  /** The idle scan time in ticks */
  public long getRoundTicks() {
    return roundTicks;
  }

  /** Duration of one step in ticks, at least 1 */
  public long getStepTicks() {
    return Math.max(1, roundTicks / STEPS_PER_ROUND);
  }

}
