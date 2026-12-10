// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

/**
 * @author Jens Wilke
 */
public class UnexpectedExceptionError extends AssertionError {

  public UnexpectedExceptionError(String message, Throwable cause) {
    super(message, cause);
  }

  public UnexpectedExceptionError(Throwable cause) {
    super(null, cause);
  }

}
