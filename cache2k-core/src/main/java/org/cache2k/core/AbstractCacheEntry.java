// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheEntry;

/**
 * Abstract class for cache entry providing suitable defaults.
 *
 * @author Jens Wilke
 */
public abstract class AbstractCacheEntry<K, V> implements CacheEntry<K, V> {

  /**
   * Prints
   */
  @Override
  public final String toString() {
    return "CacheEntry(" +
      "key=" + getKey() +
      ((getException() != null) ? ", exception=" + getException() + ", " : ", " +
        "valueHashCode=" + getValue().hashCode() + ")");
  }

}
