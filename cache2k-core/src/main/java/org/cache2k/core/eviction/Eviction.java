// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.jspecify.annotations.Nullable;
import org.cache2k.core.Entry;
import org.cache2k.core.IntegrityState;
import org.cache2k.core.internal.NeedsClose;

import java.util.function.Supplier;

/**
 * Interface to the eviction data structure.
 *
 * @author Jens Wilke
 */
@SuppressWarnings("rawtypes")
public interface Eviction extends NeedsClose {

  /**
   * Submit a new entry to the eviction for inserting into the replacement list.
   * However, eviction should not be triggered (which in turn triggers a hash table
   * update) since the hash segment lock is hold at the moment.
   *
   * @param pendingEviction returned by {@link #evictEventuallyBeforeInsertOnSegment(int)}:
   *        entries evicted from the hash table, removed from the replacement list in the
   *        same locked section as the insert
   */
  boolean submitWithoutTriggeringEviction(Entry e, @Nullable Object pendingEviction);

  /**
   * Finish an eviction returned by {@link #evictEventuallyBeforeInsertOnSegment(int)} if no
   * entry is submitted, because the insert found an entry already present.
   */
  void completeEviction(int hashCodeHint, @Nullable Object pendingEviction);

  /** Removal reason: the entry never had data. */
  int REMOVED_VIRGIN = 0;
  /** Removal reason: the entry expired. */
  int REMOVED_EXPIRED = 1;
  /** Removal reason: removed by an operation, or because the cache is disabled. */
  int REMOVED = 2;

  /**
   * The entry was removed from the hash table, remove it from the replacement list and
   * count the removal according to the reason. Does nothing if the entry is removed
   * already, by a concurrent clear. Eviction is not triggered, since the hash segment lock
   * is hold at the moment.
   *
   * @param reason {@link #REMOVED_VIRGIN}, {@link #REMOVED_EXPIRED} or {@link #REMOVED}
   */
  void removeWithoutTriggeringEviction(Entry e, int reason);

  /** The segments keep the content of evicted entries in a cold storage, see {@link ColdStorage} */
  default boolean hasColdStorage() {
    return false;
  }

  /**
   * Take the content of the stub out of the cold storage of its segment and pass it to the
   * callback, see {@link ColdStorage#take}, and count the stub off. Called with the entry lock of
   * the stub held, see {@code ColdStorageSupport} and the design note cold storage and clear.
   *
   * @param clearCount read before a lookup found the stub in the hash table: changed, a clear
   *                   removed it and freed its address
   * @return the raw expiry of the content, or {@link ColdStorage#GONE}, also after a clear
   */
  default <K, V> long restoreFromColdStorage(Entry<K, V> stub, ColdStorage.Restore<K, V> restore,
                                             int clearCount) {
    throw new UnsupportedOperationException("no cold storage");
  }

  /**
   * A write on the stub that does not read its content: release the address, the stub becomes a
   * live entry without data, see {@link Entry#stubToVirgin()}, and is counted off. The clear
   * count as for {@link #restoreFromColdStorage}.
   *
   * @return false if a clear removed the stub
   */
  default <K, V> boolean releaseStub(Entry<K, V> stub, int clearCount) {
    throw new UnsupportedOperationException("no cold storage");
  }

  /**
   * Number of stubs, entries in the hash table whose content is in a cold storage, see
   * {@link ColdStorage}. Not in the size of the eviction.
   */
  default long getStubCount() {
    return 0;
  }

  /**
   * Answer to a drop queue entry whose stub was dropped, in the segment of the key, see
   * {@link ColdStorage#release}. Nothing if the cache was cleared since: the clear freed the
   * address.
   *
   * @param key the key object, {@code null} for int and long keys
   * @param hashCode the stored hash code, see {@link EntryData#getStoredHashCode()}
   * @param clearCount the clear count of the cache when the stub was known to hold the address, see
   *                   {@link HeapCacheForEviction#getClearOrCloseCount()}
   */
  default void releaseFromColdStorage(@Nullable Object key, long hashCode, int address,
                                      int clearCount) {
    throw new UnsupportedOperationException("no cold storage");
  }

  /**
   * All content of the cold storages goes away, for {@code removeAll()}, see
   * {@link ColdStorage#dropAll()}. Called without a lock held.
   */
  default void dropColdStorage() { }

  /**
   * Updates the weight on the entry and recalculates the total weight if needed.
   *
   * <p>Expected not to hold the entry lock, which means, that this does not run
   * in sync with the actual update. That is okay as long as it runs after every
   * update.
   *
   * <p>Since we need to lock the eviction structure, this can happen in a separate thread.
   *
   * @return hint whether eviction should be run. for a bulk operation we want to do
   *         eviction once, so not do it within this method
   */
  boolean updateWeight(Entry e);

  /**
   * Evict if needed, focused on the segment addressed by the hash code.
   * Called before a new entry is inserted (changed from after in v1.4)
   *
   * @return {@code null} or the evicted entries, which are removed from the hash table but
   *         not yet from the replacement list. The caller passes them to
   *         {@link #submitWithoutTriggeringEviction(Entry, Object)} or
   *         {@link #completeEviction(int, Object)}, to save one acquisition of the eviction
   *         lock per insert.
   */
  @Nullable Object evictEventuallyBeforeInsertOnSegment(int hashCodeHint);

  /**
   * Evict if needed, checks all segments.
   * Called before a new entry is inserted (changed from after in v1.4)
   */
  void evictEventuallyBeforeInsert();

  /**
   * Evict if needed, checks all segments.
   */
  void evictEventually();

  /**
   * Scan for idle entries and evict them: entries without access since their last idle scan
   * or insert, which was at least one idle scan time ago. Stops at the first entry that is not
   * due, i.e. its last idle scan is younger.
   *
   * @param maxScan maximum entries to scan
   * @param stamp current time as idle stamp, set on the scanned entries, see
   *              {@link IdleStampClock}
   * @return number of evicted entries
   * @see IdleScan
   */
  long evictIdleEntries(int maxScan, int stamp);

  /**
   * Idle stamp for inserts until the next call. Called by the idle scan at each wakeup.
   *
   * @see IdleStampClock#insertStamp(long)
   */
  void updateIdleScanClock(int stamp);

  /**
   * The eviction segment of the entry, for an extension that keeps state per segment. This
   * eviction if it has no segments.
   *
   * @param intHash the int hash of the entry, see {@link Entry#intHash()}
   */
  default Eviction getSegment(int intHash) {
    return this;
  }

  /**
   * All eviction segments, see {@link #getSegment(int)}.
   */
  default Eviction[] getSegments() {
    return new Eviction[]{this};
  }

  /**
   * Remove all entries from the eviction data structure.
   *
   * @return entry count
   */
  long removeAll();

  /**
   * Runs job making sure concurrent evictions operations pause.
   */
  <T> T runLocked(Supplier<T> j);

  void checkIntegrity(IntegrityState integrityState);

  /**
   * Get metrics related to the eviction. No lock is needed before calling this method.
   * Best efforts are made to extract consistent statistics and keep interruption short.
   */
  EvictionMetrics getMetrics();

  /**
   * {@link #getMetrics()} for a caller that holds the lock through {@link #runLocked}. The
   * lock is not reentrant.
   */
  EvictionMetrics getMetricsLocked();

  /**
   * The peak of the inserts in flight, as {@link EvictionMetrics#getPeakInFlight()}, read
   * without a lock for the lock segments of the hash table, which it passes after each insert.
   * A stale value only delays their grow.
   */
  int getPeakInFlightWithoutLock();

  /**
   * {@code toString()} for a caller that holds the lock through {@link #runLocked}.
   */
  String toStringLocked();

  boolean isWeigherPresent();

  /**
   * Change the capacity. If capacity is reduced, it will evict entries
   * before returning.
   */
  void changeCapacity(long entryCountOrWeight);

}
