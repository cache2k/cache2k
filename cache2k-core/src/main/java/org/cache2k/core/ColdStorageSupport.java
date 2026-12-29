// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.api.CommonMetrics;
import org.cache2k.core.eviction.AbstractEviction;
import org.cache2k.core.eviction.ColdStorage;
import org.cache2k.core.eviction.EntryData;
import org.cache2k.core.eviction.Eviction;
import org.jspecify.annotations.Nullable;

/**
 * The stubs of a heap cache with a cold storage, see {@link ColdStorage}: evict an entry into
 * the storage, it stays in the hash table as a stub; restore a stub found by an operation on its
 * key; drop a stub whose content went away. One per cache, used by the hooks of
 * {@link HeapCache}.
 *
 * <p>Lock order: entry, hash table segment, eviction segment. The eviction lock is taken nested
 * in the hash table segment lock to evict into the storage and to restore, as
 * {@link HeapCache#removeEntry} nests them, so a clear cannot come between.
 *
 * @author Jens Wilke
 */
@SuppressWarnings({"unchecked", "rawtypes"})
final class ColdStorageSupport<K, V> {

  private final HeapCache<K, V> cache;
  private final CommonMetrics.Updater metrics;
  private final Restore restore = new Restore();

  ColdStorageSupport(HeapCache<K, V> cache, CommonMetrics.Updater metrics) {
    this.cache = cache;
    this.metrics = metrics;
  }

  private HashTable<K, V> hash() {
    return cache.getHashTable();
  }

  private Eviction eviction() {
    return cache.getEviction();
  }

  private @Nullable K keyForLookup(@Nullable K key) {
    return cache.isKeyObjInEntry() ? key : null;
  }

  /** See {@link HeapCache}{@code .restoreIfStub}: a stub gets its content back, or is dropped */
  @Nullable Entry<K, V> restoreIfStub(Entry<K, V> e, @Nullable K key, int hc, long val) {
    return e.isStub() ? resurrect(e, key, hc, val) : e;
  }

  /**
   * See {@link HeapCache}{@code .restoreForReader}: if the entry is a stub, restore it and
   * return the current entry of the key with its hit recorded, the same entry, or {@code null}.
   * This is the path for a stub found by the lookup and for an entry evicted after the lookup,
   * so a reader does not report a miss while the data is in the cold storage.
   */
  @Nullable Entry<K, V> restoreForReader(Entry<K, V> e, @Nullable K key, int hc, long val) {
    if (!e.isStub()) {
      return e;
    }
    metrics.heapHitButNoRead();
    Entry<K, V> current = resurrect(e, key, hc, val);
    if (current != null) {
      cache.recordHit(current);
    }
    return current;
  }

  /** Key and hash from the entry, see {@link #restoreForReader(Entry, Object, int, long)} */
  private @Nullable Entry<K, V> restoreForReader(Entry<K, V> e) {
    int hc = cache.spreadHashFromEntry(e);
    return restoreForReader(e, keyForLookup(e.getKeyObj()), hc, e.hashCode);
  }

  /** See {@link HeapCache}{@code .peekEntryNotFresh}: a stub is the same entry restored */
  @Nullable Entry<K, V> peekEntryNotFresh(Entry<K, V> e) {
    Entry<K, V> current = restoreForReader(e);
    if (current == null) {
      metrics.peekMiss();
      return null;
    }
    if (current.hasFreshData(cache.getClock())) {
      return current;
    }
    metrics.peekHitNotFresh();
    return null;
  }

  /** See {@link HeapCache}{@code .peekValueNotFresh} and {@link #peekEntryNotFresh(Entry)} */
  @Nullable V peekValueNotFresh(Entry<K, V> e) {
    Entry<K, V> current = restoreForReader(e);
    if (current == null) {
      metrics.peekMiss();
      return null;
    }
    Object v = Entry.freshValueOrWrapper(current.getRawValueOrWrapper(), cache.getClock());
    if (v != null) {
      return HeapCache.returnValue(v);
    }
    metrics.peekHitNotFresh();
    return null;
  }

  /**
   * See {@link HeapCache}{@code .containsKeyNotFresh} and {@link #peekEntryNotFresh(Entry)}.
   * The hits are no reads.
   */
  boolean containsKeyNotFresh(Entry<K, V> e) {
    Entry<K, V> current = restoreForReader(e);
    if (current == null) {
      return false;
    }
    metrics.heapHitButNoRead();
    return current.hasFreshData(cache.getClock());
  }

  /**
   * The lookup found a stub: restore or drop it and look up again, until the key has no stub.
   * Runs without a lock held, so it can run the eviction that the restored entry needs.
   */
  Entry<K, V> resurrect(Entry<K, V> e, @Nullable K key, int hc, long val) {
    do {
      boolean evict;
      synchronized (e) {
        evict = resurrectOrDrop(e, hc);
      }
      if (evict) {
        eviction().evictEventually();
      }
      e = hash().lookup(keyForLookup(key), hc, val);
    } while (e != null && e.isStub());
    return e;
  }

  /**
   * Take the content of the stub out of the cold storage and put it back into the stub, which
   * stays in the hash table: no entry object is created. Within the hash table segment lock and,
   * nested, the eviction lock, see {@link Restore}. Afterwards the entry enters the replacement
   * list like a new entry, the ghost check of the eviction included, and its expiry timer
   * starts. If the content is gone or expired, the stub is dropped, it is gone afterwards and
   * the key is absent. A stub is never processing: an operation that locks one looks it up
   * again, see {@link Entry#isEvicted()}.
   *
   * @return true if an eviction is needed
   */
  private boolean resurrectOrDrop(Entry<K, V> e, int hc) {
    if (!e.isStub()) {
      return false;
    }
    HashTable<K, V> hash = hash();
    long rawExpiry;
    int clearCount;
    hash.lockSegment(hc);
    try {
      if (!hash.containsWithinLock(e, hc)) {
        e.setGone();
        return false;
      }
      rawExpiry = eviction().restoreFromColdStorage(e, restore);
      if (e.isStub()) {
        removeStubWithinLock(e, hc);
        return false;
      }
      hash.countStubsWithinLock(hc, -1);
      clearCount = hash.getClearOrCloseCount();
    } finally {
      hash.unlockSegment(hc);
    }
    boolean evict = submit(e, clearCount);
    cache.setValueAndRestartTimer(e, e.getValueOrWrapper(), rawExpiry, 0);
    return evict;
  }

  /**
   * A write on the stub that does not read the old content, e.g. a put: the address goes back
   * to the cold storage, which frees the content, see {@link ColdStorage#release}, and the stub
   * becomes a live entry without data, like a new entry, see {@link Entry#stubToVirgin()}; the
   * expiry policy sees no old entry. The same locks as {@link #resurrectOrDrop}: a clear cannot
   * come between the check that the stub is in the table and the release. Afterwards the entry enters the replacement
   * list. If a clear removed the stub, it is gone afterwards. Called with the entry lock held.
   *
   * @return true if an eviction is needed, the caller runs it after the entry lock
   */
  boolean releaseStub(Entry<K, V> e, int hc) {
    if (!e.isStub()) {
      return false;
    }
    HashTable<K, V> hash = hash();
    int clearCount;
    hash.lockSegment(hc);
    try {
      if (!hash.containsWithinLock(e, hc)) {
        e.setGone();
        return false;
      }
      clearCount = hash.getClearOrCloseCount();
      eviction().releaseFromColdStorage(e.getKeyObj(), e.hashCode, e.getStubAddress(),
        clearCount);
      e.stubToVirgin();
      hash.countStubsWithinLock(hc, -1);
    } finally {
      hash.unlockSegment(hc);
    }
    return submit(e, clearCount);
  }

  /**
   * The callback of {@link ColdStorage#take}: puts the content back into the stub, unless it
   * expired, then the stub stays and the caller drops it. Called with the locks of the entry, of
   * its hash table segment and of the eviction segment held. Without state, so one serves all
   * restores: take returns the expiry for the timer, which starts after the locks.
   */
  private final class Restore implements ColdStorage.Restore<K, V> {

    @Override
    public void restore(EntryData<K, V> stub, EntryData<K, V> content) {
      assert content.getStoredHashCode() == stub.getStoredHashCode();
      restore(stub, content.getRawValueOrWrapper(), content.getRawExpiry(),
        content.getHotAndWeight());
    }

    @Override
    public void restore(EntryData<K, V> stub, Object rawValueOrWrapper, long rawExpiry,
                        int hotAndWeight) {
      Entry<K, V> e = (Entry<K, V>) stub;
      if (Math.abs(rawExpiry) <= cache.getClock().ticks()) {
        return;
      }
      e.stubToLive(rawValueOrWrapper, hotAndWeight & 0xffff);
    }

  }

  /**
   * Insert the entry that lives again into the replacement list, see
   * {@code HeapCache.insertNewEntry} for the check of a concurrent clear.
   *
   * @param clearCount read with the segment lock, when the entry was known to be in the table:
   *                   a clear after it removed the entry from the table
   * @return true if an eviction is needed
   */
  private boolean submit(Entry<K, V> e, int clearCount) {
    HashTable<K, V> hash = hash();
    Eviction eviction = eviction();
    boolean evict = eviction.submitWithoutTriggeringEviction(e, null);
    if (hash.getClearOrCloseCount() != clearCount) {
      eviction.removeWithoutTriggeringEviction(e, Eviction.REMOVED_VIRGIN);
    }
    return evict;
  }

  /**
   * Remove the stub from the hash table, which takes it out of the stub count, it is gone
   * afterwards. The hash table segment lock is held.
   */
  private void removeStubWithinLock(Entry<K, V> e, int hc) {
    hash().removeWithinLock(e, hc);
    e.setGone();
  }

  /**
   * A drop queue entry of the cold storage, see {@link AbstractEviction}: drop the stub of the
   * key, if it has one. A key that is no stub any more, restored or written, is left alone, its
   * address was given back already. A stub that was restored and evicted again is dropped too,
   * its new content is lost.
   *
   * @return the address of the dropped stub, the caller releases it if above 0; 0 if none
   */
  int dropStubOf(@Nullable Object key, long hashCode) {
    HashTable<K, V> hash = hash();
    int hc = hash.spreadHashFromEntry(hashCode);
    Entry<K, V> e = hash.lookup(keyForLookup((K) key), hc, hashCode);
    if (e == null || !e.isStub()) {
      return 0;
    }
    synchronized (e) {
      if (!e.isStub()) {
        return 0;
      }
      int address = e.getStubAddress();
      hash.lockSegment(hc);
      try {
        boolean dropped = hash.removeWithinLock(e, hc);
        e.setGone();
        return dropped ? address : 0;
      } finally {
        hash.unlockSegment(hc);
      }
    }
  }

  /**
   * Evict into the cold storage of the segment: entries with fresh data become a stub, see
   * {@link org.cache2k.core.eviction.HeapCacheForEviction#evictToColdStorage}. Not: refresh
   * ahead and recorded modification times, whose state lives in the entry and would need to
   * travel with the content. In the hash table segment lock, so a clear cannot come between,
   * and, nested, the eviction lock: the entry leaves the replacement list and the storage reads
   * its content, then it becomes a stub. The entry lock is held throughout, a reader without lock
   * sees the value until it becomes a stub.
   */
  boolean evictToColdStorage(Entry<K, V> e, AbstractEviction segment) {
    assert Thread.holdsLock(e);
    assert !e.isProcessing() && !e.isEvicted();
    if (cache.isRecordModificationTime() || cache.getTiming().hasRefreshAheadPolicy() ||
      !e.hasFreshData(cache.getClock())) {
      cache.removeEntryForEviction(e);
      return false;
    }
    int hc = cache.spreadHashFromEntry(e);
    HashTable<K, V> hash = hash();
    hash.lockSegment(hc);
    try {
      if (!hash.containsWithinLock(e, hc)) {
        e.setGone();
        return false;
      }
      int address = segment.addToColdStorage(e);
      cache.getTiming().cancelExpiryTimer(e);
      hash.countStubsWithinLock(hc, 1);
      e.toStub(address);
    } finally {
      hash.unlockSegment(hc);
    }
    cache.checkForHashCodeChange(e);
    return true;
  }

  /**
   * All content goes away, before a {@code removeAll}, otherwise an operation on a removed key
   * would restore it. The stubs are dropped by later evictions, paced.
   */
  void dropColdStorage() {
    eviction().dropColdStorage();
  }

}
