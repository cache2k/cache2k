// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

import org.jspecify.annotations.Nullable;

/**
 * Reduced interface to return a value selected by a key object. Cache users
 * of a read-through cache may choose this simple interface for requesting data
 * only, rather to use the full-blown cache interface.
 *
 * @author Jens Wilke
 */
public interface KeyValueSource<K, V> extends DataAware<K, V> {

  /**
   * Returns a value associated with this key.
   *
   * @see Cache#get(Object)
   */
  @Nullable V get(K key);

}
