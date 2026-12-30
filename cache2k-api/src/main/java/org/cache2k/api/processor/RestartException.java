// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.processor;

import org.cache2k.api.CacheException;

/**
 * Used by the entry processor to abort the processing to carry out
 * some, possibly asynchronous, processing.
 *
 * @author Jens Wilke
 */
public class RestartException extends CacheException {

  /**
   * Used for internal flow control, no need to carry a
   * message or stack trace. Disabling the stack trace speeds up processing.
   * @see <a href="https://github.com/cache2k/cache2k/issues/170"/>
   */
  protected RestartException() {
    super(null, null, false, false);
  }

}
