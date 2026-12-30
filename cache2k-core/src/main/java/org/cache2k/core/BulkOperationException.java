// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheException;

/**
 * @author Jens Wilke
 */
public class BulkOperationException extends CacheException {

  public BulkOperationException(int exceptionCount, int totalOperationsCount, Throwable cause) {
    super(exceptionCount + " out of " + totalOperationsCount +
      " completed with exception, one as cause", cause);
  }
}
