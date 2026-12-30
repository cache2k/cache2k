// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

import org.jspecify.annotations.Nullable;

/**
 * Base class of all cache exceptions.
 *
 * @author Jens Wilke
 */
public class CacheException extends RuntimeException {

  protected CacheException(@Nullable String message, @Nullable Throwable cause,
                           boolean enableSuppression,
                           boolean writableStackTrace) {
    super(message, cause, enableSuppression, writableStackTrace);
  }

  public CacheException() { }

  public CacheException(String message) {
    super(message);
  }

  public CacheException(String message, Throwable cause) {
    super(message, cause);
  }

  public CacheException(Throwable cause) {
    super(cause);
  }

}
