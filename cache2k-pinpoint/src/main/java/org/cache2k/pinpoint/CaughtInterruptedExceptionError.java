// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

/**
 * Test was aborted. Exception to rethrow an {@link InterruptedException}
 *
 * @author Jens Wilke
 */
public class CaughtInterruptedExceptionError extends AssertionError {

  public CaughtInterruptedExceptionError(Throwable cause) {
    super(cause);
  }

}
