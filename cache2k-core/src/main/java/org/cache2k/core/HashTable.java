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
 * <p>An abstract class, not an interface: the heap cache calls {@link #lookup} on every hit.
 * Through an interface the JIT checks the class of the receiver first, also with one
 * implementation loaded, one load and one branch per hit (seen with {@code perfasm},
 * {@code CacheBench.peekHit} 5% slower). Through an abstract class, class hierarchy analysis binds
 * the call directly while only one loaded class implements the method, as with core alone. An
 * extension that brings its own implementation should make it a final class.
 *
 * @author Jens Wilke
 */
public abstract class HashTable<K, V> {

  /**
   * The entry of the key, or {@code null}.
   *
   * @param key {@code null} if the key is stored in the hash code field of the entry
   * @param keyValue the stored hash code or key, see {@link Entry#hashCode}
   */
  public abstract @Nullable Entry<K, V> lookup(@Nullable K key, int hash, long keyValue);

  /**
   * Insert the entry, if no entry of the key is present. The segment lock of the hash is held.
   *
   * @return the inserted entry, or the entry of the key that is present
   */
  public abstract Entry<K, V> insertWithinLock(Entry<K, V> e, int hash, long keyValue);

  /**
   * Remove the entry, takes the segment lock.
   *
   * @return true, if the entry was in the table
   */
  public abstract boolean remove(Entry<K, V> e);

  /**
   * Remove the entry, the segment lock of the hash is held.
   *
   * @return true, if the entry was in the table
   */
  public abstract boolean removeWithinLock(Entry<K, V> e, int hash);

  /**
   * Take the write lock of the segment of the hash, release it with
   * {@link #unlockSegment(int)} and the same hash.
   */
  public abstract void lockSegment(int hash);

  public abstract void unlockSegment(int hash);

  /**
   * Expand the table or grow the segments, if needed. Called after an insert, no lock may be
   * held.
   *
   * @param writers the peak of the threads inserting at the same time, from the eviction
   */
  public abstract void checkExpand(int hash, int writers);

  /**
   * The spread hash code from the hash code stored in the entry. For int and long keys the
   * key is stored, the spread is calculated again.
   */
  public abstract int spreadHashFromEntry(long hc);

  /**
   * Number of entries, stubs of a cold storage included, they are counted by the eviction, see
   * {@code Eviction.getStubCount()}. May not be called when a lock is held.
   */
  public abstract long getSize();

  /** Number of entries including the stubs, all segments are locked. */
  public abstract long getSizeWithGlobalLock();

  /** Counts clear and close, an iterator checks it to stop. */
  public abstract int getClearOrCloseCount();

  /** The entry table for the iterator, {@code null} when closed. */
  public abstract Entry<K, V>[] getEntries();

  /** Count the entries by scanning the table, for integrity checks. */
  public abstract long calcEntryCount();

  /** Lock all segments and run the job. */
  public abstract <T> T runTotalLocked(Supplier<T> j);

  /** Remove all entries, all segments are locked. */
  public abstract void clearWhenLocked();

  /** Discard the entry table, all segments are locked. */
  public abstract void close();

}
