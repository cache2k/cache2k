// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.operation;

import org.cache2k.api.DataAwareCustomization;

/**
 * Allows giving cached values a weight and limit the cache capacity by total weight.
 *
 * @author Jens Wilke
 */
public interface Weigher<K, V> extends DataAwareCustomization<K, V> {

  /**
   * Returns a weight for the given cached value. This will be called after a value is
   * inserted or updated.
   *
   * <p>The cache implementations may derive an approximate value which has less precision.
   * The total weight in the statistics represents an approximation as well.
   *
   * @return a positive value representing the relative weight in comparison to the other
   * entries in the cache.
   */
  int weigh(K key, V value);

}
