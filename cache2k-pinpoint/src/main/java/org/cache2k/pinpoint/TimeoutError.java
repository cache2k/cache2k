// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import java.time.Duration;

/**
 * Test aborted due to timeout
 *
 * @author Jens Wilke
 */
public class TimeoutError extends AssertionError {

  public TimeoutError(Duration timeout) {
    this(null, timeout);
  }

  public TimeoutError(String description, Duration timeout) {
    super(message(description, timeout));
  }

  static String message(String description, Duration timeout) {
    if (description != null) {
      return description + ". Timeout after " + readableDuration(timeout);
    }
    return "Timeout after " + readableDuration(timeout);
  }

  static String readableDuration(Duration timeout) {
    long seconds = timeout.getSeconds();
    if (seconds % 60 == 0 & seconds != 0) {
      return (seconds / 60) + " minutes";
    }
    return seconds + " seconds";
  }

}
