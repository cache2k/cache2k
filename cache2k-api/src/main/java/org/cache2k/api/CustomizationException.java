// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

import org.cache2k.api.expiry.ExpiryPolicy;
import org.cache2k.api.io.CacheLoader;

/**
 * Wraps an exception thrown from a cache customization such as the
 * {@link ExpiryPolicy}, {@link CacheLoader} or
 * {@link org.cache2k.api.event.CacheEntryOperationListener}
 *
 * @author Jens Wilke
 */
public class CustomizationException extends CacheException {

  public CustomizationException(String message) {
    super(message);
  }

  public CustomizationException(Throwable cause) {
    super(cause);
  }

  public CustomizationException(String message, Throwable cause) {
    super(message, cause);
  }

}
