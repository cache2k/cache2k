// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.io;

import org.cache2k.api.CacheException;

/**
 * Exception to wrap a loader exception. When an exception is thrown by the loader
 * and rethrown to the application it is wrapped in this exception.
 *
 * <p>It is possible to register a custom behavior how exceptions are rethrown (propagated)
 * with the {@link ExceptionPropagator}.
 *
 * <p>A single loader exception may be thrown multiple times to the application, if
 * the exception is cached. On the other hand, it is possible to suppress a loader
 * exception if the cache still contains data. This is controlled by the{@link ResiliencePolicy}.
 *
 * <p>In case one cached exception is thrown many times with in a timespan, it contains
 * the string {@code expiry=<timestamp>}. This is the behavior of the standard
 * {@link ExceptionPropagator}
 *
 * @author Jens Wilke
 * @since 2
 */
public class CacheLoaderException extends CacheException {

  public CacheLoaderException(String message, Throwable ex) {
    super(message, ex);
  }

  public CacheLoaderException(Throwable ex) {
    super(ex);
  }

}
