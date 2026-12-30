// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.internal.CommonMetrics;
import org.cache2k.core.eviction.AbstractEviction;
import org.cache2k.core.eviction.ColdStorage;
import org.cache2k.core.eviction.EntryData;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.eviction.HeapCacheForEviction;
import org.jspecify.annotations.Nullable;

/**
 * The stubs of a heap cache with a cold storage, see {@link ColdStorage}: evict an entry into
 * the storage, it stays in the hash table as a stub; restore a stub found by an operation on its
 * key; drop a stub whose content went away. One per cache, used by the hooks of
 * {@link HeapCache}.
 *
 * <p>The storage is called with the entry lock and the eviction lock held, no hash table segment
 * lock: a concurrent clear is told by its clear count, or for the eviction to a stub by the entry
 * not being in the replacement list any more, see {@link #confirmInTable} and the design note cold
 * storage and clear. The stubs are counted by the eviction segments.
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
   * stays in the hash table: no entry object is created. Afterwards the entry enters the
   * replacement list like a new entry, the ghost check of the eviction included, and its expiry
   * timer starts. If the content is gone or expired, the stub is dropped, it is gone afterwards
   * and the key is absent. A stub is never processing: an operation that locks one looks it up
   * again, see {@link Entry#isEvicted()}. Against a concurrent clear, see
   * {@link #confirmInTable}: only the eviction lock, no hash table segment lock.
   *
   * @return true if an eviction is needed
   */
  private boolean resurrectOrDrop(Entry<K, V> e, int hc) {
    if (!e.isStub()) {
      return false;
    }
    int clearCount = hash().getClearOrCloseCount();
    if (!confirmInTable(e, hc)) {
      return false;
    }
    long rawExpiry = eviction().restoreFromColdStorage(e, restore, clearCount);
    if (e.isStub()) {
      removeStub(e, hc);
      return false;
    }
    boolean evict = submit(e, clearCount);
    cache.setValueAndRestartTimer(e, e.getValueOrWrapper(), rawExpiry, 0);
    return evict;
  }

  /**
   * A stub leaves the hash table without its entry lock only by a clear, which frees all
   * addresses. Read the clear count before, then this lookup without lock finds the stub: it was
   * in the table after the count was read. Under the eviction lock, the count unchanged means no
   * clear since, a clear holds all eviction locks: the stub is still in the table, its address
   * valid. See the design note cold storage and clear.
   *
   * @return false if a clear removed the stub, it is gone now
   */
  private boolean confirmInTable(Entry<K, V> e, int hc) {
    if (hash().lookup(keyForLookup(e.getKeyObj()), hc, e.hashCode) != e) {
      e.setGone();
      return false;
    }
    return true;
  }

  /**
   * A write on the stub that does not read the old content, e.g. a put: the address goes back
   * to the cold storage, which frees the content, see {@link ColdStorage#release}, and the stub
   * becomes a live entry without data, like a new entry, see {@link Entry#stubToVirgin()}; the
   * expiry policy sees no old entry. A clear as for {@link #resurrectOrDrop}. Afterwards the
   * entry enters the replacement list. If a clear removed the stub, it is gone afterwards. Called
   * with the entry lock held.
   *
   * @return true if an eviction is needed, the caller runs it after the entry lock
   */
  boolean releaseStub(Entry<K, V> e, int hc) {
    if (!e.isStub()) {
      return false;
    }
    int clearCount = hash().getClearOrCloseCount();
    if (!confirmInTable(e, hc)) {
      return false;
    }
    if (!eviction().releaseStub(e, clearCount)) {
      e.setGone();
      return false;
    }
    return submit(e, clearCount);
  }

  /**
   * The callback of {@link ColdStorage#take}: puts the content back into the stub, unless it
   * expired, then the stub stays and the caller drops it. Called with the locks of the entry and
   * of the eviction segment held. Without state, so one serves all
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
   * @param clearCount read before a lookup found the entry in the table, see
   *                   {@link #confirmInTable}: a clear after it removed the entry from the table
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
   * Remove the stub from the hash table, it is gone afterwards; the caller counted it off. After
   * a clear it is not in the table any more, nothing to remove.
   */
  private void removeStub(Entry<K, V> e, int hc) {
    HashTable<K, V> hash = hash();
    hash.lockSegment(hc);
    try {
      hash.removeWithinLock(e, hc);
      e.setGone();
    } finally {
      hash.unlockSegment(hc);
    }
  }

  /**
   * A drop queue entry of the cold storage, see {@link AbstractEviction}: drop the stub of the
   * key, if it has one. A key that is no stub any more, restored or written, is left alone, its
   * address was given back already. A stub that was restored and evicted again is dropped too,
   * its new content is lost.
   *
   * @return the address of the dropped stub, the caller releases it if above 0, or
   *         {@link HeapCacheForEviction#NO_STUB}
   */
  long dropStubOf(@Nullable Object key, long hashCode) {
    HashTable<K, V> hash = hash();
    int hc = hash.spreadHashFromEntry(hashCode);
    Entry<K, V> e = hash.lookup(keyForLookup((K) key), hc, hashCode);
    if (e == null || !e.isStub()) {
      return HeapCacheForEviction.NO_STUB;
    }
    synchronized (e) {
      if (!e.isStub()) {
        return HeapCacheForEviction.NO_STUB;
      }
      int address = e.getStubAddress();
      hash.lockSegment(hc);
      try {
        boolean dropped = hash.removeWithinLock(e, hc);
        e.setGone();
        return dropped ? address : HeapCacheForEviction.NO_STUB;
      } finally {
        hash.unlockSegment(hc);
      }
    }
  }

  /**
   * Evict into the cold storage of the segment: entries with fresh data become a stub, see
   * {@link org.cache2k.core.eviction.HeapCacheForEviction#evictToColdStorage}. Not: refresh
   * ahead and recorded modification times, whose state lives in the entry and would need to
   * travel with the content. In the eviction lock the entry leaves the replacement list, the
   * storage reads its content and it is counted as stub, see
   * {@link AbstractEviction#addToColdStorage}, which also tells a clear; then it becomes a stub.
   * The entry lock is held throughout, a reader without lock sees the value until it becomes a
   * stub.
   */
  boolean evictToColdStorage(Entry<K, V> e, AbstractEviction segment) {
    assert Thread.holdsLock(e);
    assert !e.isProcessing() && !e.isEvicted();
    if (cache.isRecordModificationTime() || cache.getTiming().hasRefreshAheadPolicy() ||
      !e.hasFreshData(cache.getClock())) {
      cache.removeEntryForEviction(e);
      return false;
    }
    long address = segment.addToColdStorage(e);
    if (address == AbstractEviction.CLEARED) {
      e.setGone();
      return false;
    }
    cache.getTiming().cancelExpiryTimer(e);
    e.toStub((int) address);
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
