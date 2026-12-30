// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheException;

/**
 * Used to rethrow if we get an {@link InterruptedException}
 *
 * @author Jens Wilke
 */
public class CacheOperationInterruptedException extends CacheException {

  /**
   * Set interrupt state again and propagate exception as {@link CacheOperationInterruptedException}
   */
  public static void propagate(InterruptedException ex) {
    Thread.currentThread().interrupt();
    throw new CacheOperationInterruptedException(ex);
  }

  public CacheOperationInterruptedException(InterruptedException original) {
    super(original);
  }
}
