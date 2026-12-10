// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

/**
 * Simple time reference abstraction for timing related assertions.
 *
 * @author Jens Wilke
 * @see TimeBox
 */
public interface PinpointClock {

  /**
   * Returns the current time
   */
  long ticks();

}
