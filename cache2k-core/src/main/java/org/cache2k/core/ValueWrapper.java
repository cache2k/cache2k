// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

/**
 * Base class of wrapper object used instead of the real cached value in a cache entry.
 *
 * @author Jens Wilke
 */
public abstract class ValueWrapper<V> {

  /**
   * Return value or propagate exception.
   */
  public abstract V getValue();

}
