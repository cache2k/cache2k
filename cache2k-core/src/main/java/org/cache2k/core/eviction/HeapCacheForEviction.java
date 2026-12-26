// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.core.Entry;
import org.jspecify.annotations.Nullable;

/**
 * Interface for the eviction to the heap cache hash. By separating this, the
 * eviction code has no direct dependency on the heap cache and we can
 * unit test the eviction without a complete cache.
 *
 * @author Jens Wilke
 */
public interface HeapCacheForEviction<K, V> {

  /**
   * After removing the entry from the eviction data structure,
   * remove it from the hash table.
   */
  void removeEntryForEviction(Entry<K, V> e);

}
