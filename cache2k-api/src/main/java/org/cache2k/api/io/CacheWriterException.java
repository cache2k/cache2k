// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.io;

import org.cache2k.api.CustomizationException;

/**
 * Wraps an exception caused by a writer.
 *
 * @author Jens Wilke
 * @since 2
 */
public class CacheWriterException extends CustomizationException {

  public CacheWriterException(Throwable cause) {
    super(cause);
  }

}
