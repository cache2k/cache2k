// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

/**
 * An internal error condition in the cache was detected that actually
 * never is supposed to happen. If you get this error or subclasses of it,
 * please file a bug report.
 *
 * @author Jens Wilke; created: 2014-06-03
 */
public class CacheInternalError extends Error {

  public CacheInternalError(String message) {
    super(message);
  }

  public CacheInternalError(String message, Throwable cause) {
    super(message, cause);
  }

}
