// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

/**
 */
public class TestingParameters {

  /**
   * Maximum time in millis we wait for an event to finish. Might need to be increased in loaded environments.
   */
  public static final long MAX_FINISH_WAIT_MILLIS = calculateMaxFinishWait();

  /**
   * Minimum amount of time that we expect to pass in waiting for an event.
   */
  public static final long MINIMAL_TICK_MILLIS = 3;

  /**
   * We cannot use this at the moment since the constant {@link #MAX_FINISH_WAIT_MILLIS}
   * is used inside test annotations.
   */
  static long calculateMaxFinishWait() {
    if (System.getProperty("org.cache2k.test.timeout") != null) {
      return Long.parseLong(System.getProperty("org.cache2k.test.timeout"));
    } else {
      return 60000;
    }
  }

}
