// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.support;

/**
 * @author Jens Wilke
 */
public interface CommonValues {

  /**
   * Arbitrary large time duration that we expect never to pass during a test run
   */
  long BIG_DURATION_TICKS = 60 * 1000 * 1000;

  /**
   * Global timeout used everywhere when we wait for an operation that is expected
   * to complete.
   */
  long TIMEOUT_MILLIS = 68 * 1000;

  /**
   * Highest time in the future we expect to work.
   */
  long TIME_MAX_MILLIS = Long.MAX_VALUE - 1;

}
