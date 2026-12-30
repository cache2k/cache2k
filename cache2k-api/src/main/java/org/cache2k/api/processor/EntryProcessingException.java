// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.processor;

import org.cache2k.api.CacheException;

/**
 * The wrapped exception from entry processing.
 *
 * @author Jens Wilke
 * @see EntryProcessor
 * @see org.cache2k.api.Cache#invoke(Object, EntryProcessor)
 */
public class EntryProcessingException extends CacheException {

  public EntryProcessingException(Throwable cause) {
    super(cause);
  }

}
