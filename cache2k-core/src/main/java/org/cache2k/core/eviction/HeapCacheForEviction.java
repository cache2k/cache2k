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

  /**
   * Evict the entry into the cold storage of its segment: it stays in the hash table as a stub
   * without data, see {@link ColdStorage}. If it does not qualify, it is removed like
   * {@link #removeEntryForEviction}. Called with the entry lock held.
   *
   * @param segment the eviction segment of the entry, see {@link AbstractEviction#addToColdStorage}
   * @return true if the entry became a stub and left the replacement list already
   */
  default boolean evictToColdStorage(Entry<K, V> e, AbstractEviction segment) {
    removeEntryForEviction(e);
    return false;
  }

  /**
   * A drop queue entry of the cold storage: remove the stub of the key from the hash table, if
   * there is one, see {@link ColdStorage}. Called without a lock held.
   *
   * @param key the key object, {@code null} for int and long keys
   * @param hashCode the stored hash code, see {@link EntryData#getStoredHashCode()}
   * @return the address of the dropped stub, which the caller releases if above 0, or
   *         {@link #NO_STUB}
   */
  default long dropStubOf(@Nullable Object key, long hashCode) {
    return NO_STUB;
  }

  /** See {@link #dropStubOf}, outside the range of the addresses */
  long NO_STUB = Long.MIN_VALUE;

  /**
   * Counts clear and close of the cache. A clear frees all addresses of the cold storage, so a
   * drop queue entry taken before it is not released after it, see
   * {@link AbstractEviction#releaseFromColdStorage}.
   */
  default int getClearOrCloseCount() {
    return 0;
  }

}
