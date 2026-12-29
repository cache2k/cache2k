// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * The hash table of a heap cache, see {@link HeapCache#createHashTable()}. Core uses
 * {@link StampedHash}, an extension may bring its own implementation. Writes hold the lock of
 * the segment of the hash, a lookup needs no lock.
 *
 * <p>The calls are bound without a type check when only one implementation is loaded, as with
 * core alone (CHA, class hierarchy analysis, for an interface with a single implementor). An
 * extension that brings its own implementation should make it a final class: the call sites of
 * the heap cache then see one receiver class and inline from the profile.
 *
 * @author Jens Wilke
 */
public interface HashTable<K, V> {

  /**
   * The entry of the key, or {@code null}.
   *
   * @param key {@code null} if the key is stored in the hash code field of the entry
   * @param keyValue the stored hash code or key, see {@link Entry#hashCode}
   */
  @Nullable Entry<K, V> lookup(@Nullable K key, int hash, long keyValue);

  /**
   * Insert the entry, if no entry of the key is present. The segment lock of the hash is held.
   *
   * @return the inserted entry, or the entry of the key that is present
   */
  Entry<K, V> insertWithinLock(Entry<K, V> e, int hash, long keyValue);

  /**
   * Remove the entry, takes the segment lock.
   *
   * @return true, if the entry was in the table
   */
  boolean remove(Entry<K, V> e);

  /**
   * Remove the entry, the segment lock of the hash is held. A stub leaves the stub count, see
   * {@link #countStubsWithinLock(int, int)}.
   *
   * @return true, if the entry was in the table
   */
  boolean removeWithinLock(Entry<K, V> e, int hash);

  /** True, if the entry is in the hash table. The segment lock of the hash is held. */
  boolean containsWithinLock(Entry<K, V> e, int hash);

  /**
   * Take the write lock of the segment of the hash, release it with
   * {@link #unlockSegment(int)} and the same hash.
   */
  void lockSegment(int hash);

  void unlockSegment(int hash);

  /**
   * Expand the table or grow the segments, if needed. Called after an insert, no lock may be
   * held.
   *
   * @param writers the peak of the threads inserting at the same time, from the eviction
   */
  void checkExpand(int hash, int writers);

  /**
   * Count an entry that became a stub ({@code +1}) or a stub that has data again ({@code -1}) in
   * the segment of the hash, see {@link HeapCache}{@code .restoreIfStub}: a stub stays in the
   * table, but is not in the size of the cache. A stub that is removed leaves the count with
   * the removal. The segment lock is held.
   */
  void countStubsWithinLock(int hash, int delta);

  /**
   * The spread hash code from the hash code stored in the entry. For int and long keys the
   * key is stored, the spread is calculated again.
   */
  int spreadHashFromEntry(long hc);

  /**
   * Number of entries without the stubs, the size of the cache. May not be called
   * when a lock is held.
   */
  long getSize();

  /** Number of entries including the stubs, all segments are locked. */
  long getSizeWithGlobalLock();

  /** Number of stubs, all segments are locked. */
  long getStubCountWithGlobalLock();

  /** Counts clear and close, an iterator checks it to stop. */
  int getClearOrCloseCount();

  /** The entry table for the iterator, {@code null} when closed. */
  Entry<K, V>[] getEntries();

  /** Count the entries by scanning the table, for integrity checks. */
  long calcEntryCount();

  /** Lock all segments and run the job. */
  <T> T runTotalLocked(Supplier<T> j);

  /** Remove all entries, all segments are locked. */
  void clearWhenLocked();

  /** Discard the entry table, all segments are locked. */
  void close();

}
