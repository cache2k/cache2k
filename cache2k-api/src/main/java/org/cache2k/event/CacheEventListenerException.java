// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.event;

import org.cache2k.CustomizationException;

/**
 * Wrapped exception if a listener throws an exception.
 *
 * @author Jens Wilke
 */
public class CacheEventListenerException extends CustomizationException {
  public CacheEventListenerException(Throwable cause) {
    super(cause);
  }
}
