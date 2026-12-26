// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.Cache;
import org.cache2k.CacheClosedException;

import java.util.concurrent.locks.StampedLock;
import java.util.function.Supplier;

/**
 * Simple concurrent hash table implementation using optimistic locking
 * via StampedLock for the segments locks.
 *
 * @author Jens Wilke
 */
@SuppressWarnings({"WeakerAccess", "rawtypes"})
public class StampedHash<K, V> {

  /**
   * Size of the hash table before inserting the first entry. Must be power
   * of two. Default: 64.
   */
  private static final int INITIAL_HASH_SIZE = 64;

  /**
   * Fill percentage limit. When this is reached the hash table will get
   * expanded. Default: 64. See {@link #entryCapacity(int)}.
   */
  private static final int HASH_LOAD_PERCENT = 64;

  private static final int LOCK_SEGMENTS;
  private static final int LOCK_MASK;

  /** Upper bound of the lock segments, so a cache stays small on hosts with many CPUs */
  private static final int MAX_LOCK_SEGMENTS = 256;

  /*
   * Eight segments per CPU (rounded down to a power of two), 32 with 4 CPUs. A load with
   * eviction writes two or three segments, the insert and the removal of the evicted
   * entries, and a lookup falls back to the read lock when a write intervenes; with 2 per
   * CPU the threads waited on the segment locks most of the time.
   * GraalVM: This runs at runtime, see native-image.properties
   */
  static {
    int ncpu = Runtime.getRuntime().availableProcessors();
    LOCK_SEGMENTS =
      Math.min(MAX_LOCK_SEGMENTS, 8 << (31 - Integer.numberOfLeadingZeros(ncpu)));
    LOCK_MASK = LOCK_SEGMENTS - 1;
  }

  /**
   * Counts clear and close operation on the hash.
   * Needed for the iterator to detect the need for an abort.
   */
  private volatile int clearOrCloseCount = 0;

  /**
   * Share of one segment of the entry capacity of the table. A segment above its share
   * triggers the check of the total size, see {@link #checkExpand(int)}. Although there are
   * concurrent updates/reads this field does not need to be volatile, since expansion occurs
   * very seldom.
   */
  private long segmentShare;

  private Entry<K, V>[] entries;
  /** The lock of each segment, together with its size */
  private final Segment[] locks;

  /** Cache reference, only used for CacheClosedException */
  private final Cache<?, ?> maybeClosedCache;

  /**
   * @param cache Cache reference only needed for the cache name in case of an exception
   */
  public StampedHash(Cache<?, ?> cache) {
    maybeClosedCache = cache;
  }

  {
    locks = new Segment[LOCK_SEGMENTS];
    for (int i = 0; i < LOCK_SEGMENTS; i++) {
      locks[i] = new Segment();
    }
    initArray();
  }

  @SuppressWarnings("unchecked")
  private void initArray() {
    int len = Math.max(INITIAL_HASH_SIZE, LOCK_SEGMENTS * 4);
    entries = new Entry[len];
    calcMaxFill();
  }

  public long getEntryCapacity() {
    return entryCapacity(entries.length);
  }

  /**
   * Number of entries a table with this many slots holds before it is doubled,
   * {@value #HASH_LOAD_PERCENT}%. A subclass may choose another load, e.g. by the table size.
   * Called from the constructor, so an override may only use static state.
   */
  protected long entryCapacity(int slots) {
    return slots * 1L * HASH_LOAD_PERCENT / 100;
  }

  /** For testing */
  int getTableLength() {
    return entries.length;
  }

  /** For testing */
  public long getSegmentMaxFill() {
    return segmentShare;
  }

  private void calcMaxFill() {
    segmentShare = getEntryCapacity() / LOCK_SEGMENTS;
    for (Segment l : locks) {
      l.checkSize = segmentShare;
    }
  }

  /**
   * Lookup the entry in the hash table and return it. First tries an optimistic read.
   */
  public Entry<K, V> lookup(K key, int hash, long keyValue) {
    Segment[] locks = this.locks;
    int si = hash & LOCK_MASK;
    StampedLock l = locks[si];
    long stamp = l.tryOptimisticRead();
    Entry<K, V>[] tab = entries;
    if (tab == null) {
      throw new CacheClosedException(maybeClosedCache);
    }
    Entry<K, V> e;
    int n = tab.length;
    int mask = n - 1;
    int idx = hash & (mask);
    e = tab[idx];
    for (;;) {
      if (e == null) {
        if (l.validate(stamp)) { return null; }
        break;
      }
      if (e.hashCode == keyValue && keyObjIsEqual(key, e)) {
        return e;
      }
      e = e.another;
    }
    stamp = l.readLock();
    try {
      tab = entries;
      if (tab == null) {
        throw new CacheClosedException(maybeClosedCache);
      }
      n = tab.length;
      mask = n - 1;
      idx = hash & (mask);
      e = tab[idx];
      while (e != null) {
        if (e.hashCode == keyValue && (keyObjIsEqual(key, e))) {
          return e;
        }
        e = e.another;
      }
      return null;
    } finally {
      l.unlockRead(stamp);
    }
  }

  /**
   * True, if the key object is equal. With int and long keys both are null, the key is
   * stored in {@link Entry#hashCode}. {@link Entry#getKeyObj()} is implemented by the final
   * entry classes, see {@link ObjKeyEntry}: monomorphic with one key type in use, bimorphic
   * with a key object and int or long keys.
   */
  private boolean keyObjIsEqual(K key, Entry e) {
    Object ek;
    return (ek = e.getKeyObj()) == key || (ek.equals(key));
  }

  /**
   * Insert an entry. Checks if an entry already exists.
   */
  public Entry<K, V> insertWithinLock(Entry<K, V> e, int hash, long keyValue) {
    K key = e.getKeyObj();
    int si = hash & LOCK_MASK;
    Entry<K, V> f; Object ek; Entry<K, V>[] tab = entries;
    if (tab == null) {
      throw new CacheClosedException(maybeClosedCache);
    }
    int n = tab.length, mask = n - 1, idx = hash & (mask);
    f = tab[idx];
    while (f != null) {
      if (f.hashCode == keyValue && ((ek = f.getKeyObj()) == key || (ek.equals(key)))) {
        return f;
      }
      f = f.another;
    }
    e.another = tab[idx];
    tab[idx] = e;
    locks[si].size++;
    return e;
  }

  /**
   * Checks whether expansion is needed and expand when {@link #insertWithinLock(Entry, int, long)}
   * is used. No lock may be hold when calling this method, since the table must be locked
   * completely using the proper lock order.
   *
   * <p>The table is expanded by the total number of entries, not by the fullest segment.
   * Expanding by the fullest segment makes the table size depend on the number of segments:
   * the more and smaller the segments, the further the fullest one is above the average and
   * the earlier the table expands. With 32 segments a table for 10k entries had four times
   * the slots as with 8.
   *
   * <p>The total is only summed up when the segment of the insert is above its share, then
   * the segment is not checked again until it grew by an eighth of its share, so a table
   * just below its limit does not sum up the segments on every insert. Should be called after
   * insert after giving up the lock.
   */
  public void checkExpand(int hash) {
    Segment s = locks[hash & LOCK_MASK];
    long size = s.size;
    if (size <= s.checkSize) {
      return;
    }
    if (getSizeApproximately() > getEntryCapacity()) {
      eventuallyExpand();
    } else {
      s.checkSize = size + segmentShare / 8 + 1;
    }
  }

  /**
   * Sum of the segment sizes without locking, for the expansion check.
   */
  private long getSizeApproximately() {
    long sum = 0;
    for (Segment l : locks) {
      sum += l.size;
    }
    return sum;
  }

  public StampedLock getSegmentLock(int hash) {
    return locks[hash & LOCK_MASK];
  }

  /**
   * Remove existing entry from the hash.
   *
   * @return true, if entry was found and removed.
   */
  public boolean remove(Entry<K, V> e) {
    int hash = spreadHashFromEntry(e.hashCode);
    Segment[] locks = this.locks;
    int si = hash & LOCK_MASK;
    StampedLock l = locks[si];
    long stamp = l.writeLock();
    try {
      Entry<K, V> f; Entry<K, V>[] tab = entries;
      if (tab == null) {
        throw new CacheClosedException(maybeClosedCache);
      }
      int n = tab.length, mask = n - 1, idx = hash & (mask);
      f = tab[idx];
      if (f == e) {
        tab[idx] = f.another;
        locks[si].size--;
        return true;
      }
      while (f != null) {
        Entry<K, V> another = f.another;
        if (another == e) {
          f.another = another.another;
          locks[si].size--;
          return true;
        }
        f = another;
      }
    } finally {
      l.unlockWrite(stamp);
    }
    return false;
  }

  public boolean removeWithinLock(Entry<K, V> e, int hash) {
    int si = hash & LOCK_MASK;
    Entry<K, V> f; Entry<K, V>[] tab = entries;
    if (tab == null) {
      throw new CacheClosedException(maybeClosedCache);
    }
    int n = tab.length, mask = n - 1, idx = hash & (mask);
    f = tab[idx];
    if (f == e) {
      tab[idx] = f.another;
      locks[si].size--;
      return true;
    }
    while (f != null) {
      Entry<K, V> another = f.another;
      if (another == e) {
        f.another = another.another;
        locks[si].size--;
        return true;
      }
      f = another;
    }
    return false;
  }

  /**
   * True, if the entry is in the hash table. The segment lock of the hash is held.
   */
  public boolean containsWithinLock(Entry<K, V> e, int hash) {
    Entry<K, V>[] tab = entries;
    if (tab == null) {
      throw new CacheClosedException(maybeClosedCache);
    }
    for (Entry<K, V> f = tab[hash & (tab.length - 1)]; f != null; f = f.another) {
      if (f == e) {
        return true;
      }
    }
    return false;
  }

  /**
   * Index of the lock segment of the hash, for a subclass that keeps state per segment,
   * guarded by the segment lock, see {@link #uncountedWithinLock(int)}.
   */
  protected static int segmentIndex(int hash) {
    return hash & LOCK_MASK;
  }

  /** Number of lock segments, see {@link #segmentIndex(int)} */
  protected static int segmentCount() {
    return LOCK_SEGMENTS;
  }

  /**
   * Entries of the segment not counted in the size of the cache, e.g. stubs. Read with the lock
   * of the segment held or within its optimistic read.
   */
  protected long uncountedWithinLock(int segmentIndex) {
    return 0;
  }

  /**
   * Acquire all segment locks and rehash, if really needed.
   */
  private void eventuallyExpand() {
    long[] stamps = lockAll();
    try {
      if (getSizeWithGlobalLock() <= getEntryCapacity()) {
        return;
      }
      rehash();
    } finally {
      unlockAll(stamps);
    }
  }

  /**
   * Acquire all segment locks and return an array with the lock stamps.
   */
  private long[] lockAll() {
    Segment[] locks = this.locks;
    int sn = locks.length;
    long[] stamps = new long[this.locks.length];
    for (int i = 0; i < sn; i++) {
      StampedLock l = locks[i];
      stamps[i] = l.writeLock();
    }
    return stamps;
  }

  /**
   * Release the all segment locks.
   *
   * @param stamps array with the lock stamps.
   */
  private void unlockAll(long[] stamps) {
    Segment[] locks = this.locks;
    int sn = locks.length;
    for (int i = 0; i < sn; i++) {
      locks[i].unlockWrite(stamps[i]);
    }
  }

  /**
   * Return the spreaded hash code from the hash code that is stored in the entry.
   * For int and long keys we store the key directly, so we need to calculate the spread
   * again.
   */
  protected int spreadHashFromEntry(long hc) {
    return (int) hc;
  }

  /**
   * Double the hash table size and rehash the entries. Assumes total lock.
   */
  @SuppressWarnings("unchecked")
  void rehash() {
    Entry<K, V>[] src = entries;
    if (src == null) {
      throw new CacheClosedException(maybeClosedCache);
    }
    int i, sl = src.length, n = sl * 2, mask = n - 1, idx;
    Entry<K, V>[] tab = new Entry[n];
    long count = 0; Entry next, e;
    for (i = 0; i < sl; i++) {
      e = src[i];
      while (e != null) {
        count++; next = e.another; idx = spreadHashFromEntry(e.hashCode) & mask;
        e.another = tab[idx]; tab[idx] = e;
        e = next;
      }
    }
    assert count == getSizeWithGlobalLock();
    entries = tab;
    calcMaxFill();
  }

  /**
   * Number of hash table entries without the uncounted ones, the size of the cache, see
   * {@link #uncountedWithinLock(int)}. Uses locking to read the latest changes and consistent
   * long values for 32 bit systems. May not be called when lock is held.
   */
  public long getSize() {
    long sum = 0;
    for (int i = 0; i < locks.length; i++) {
      Segment s = locks[i];
      long stamp = s.tryOptimisticRead();
      long v = s.size - uncountedWithinLock(i);
      if (!s.validate(stamp)) {
        stamp = s.readLock();
        v = s.size - uncountedWithinLock(i);
        s.unlockRead(stamp);
      }
      sum += v;
    }
    return sum;
  }

  /**
   * Number of hash table entries not counted in the size, all segments are locked.
   */
  public long getUncountedWithGlobalLock() {
    long sum = 0;
    for (int i = 0; i < locks.length; i++) {
      sum += uncountedWithinLock(i);
    }
    return sum;
  }

  /**
   * Separate version of getSize expected all segments are locked.
   */
  public long getSizeWithGlobalLock() {
    long sum = 0;
    for (Segment l : locks) {
      sum += l.size;
    }
    return sum;
  }

  /**
   * Lock all segments and run the job.
   */
  public <T> T runTotalLocked(Supplier<T> j) {
    long[] stamps = lockAll();
    try {
      return j.get();
    } finally {
      unlockAll(stamps);
    }
  }

  public void clearWhenLocked() {
    for (Segment l : locks) {
      l.size = 0;
    }
    clearOrCloseCount++;
    initArray();
  }

  public int getClearOrCloseCount() {
    return clearOrCloseCount;
  }

  /**
   * Close the cache by discarding the entry table. Assumes total lock.
   *
   * <p>Closing will be visible to other threads, because of the guarantees of the locking.
   * Using the entry table for closing has the advantage that the close check collapses with
   * the implicit null check and has no additional overhead.
   */
  public void close() {
    clearOrCloseCount++;
    entries = null;
  }

  /**
   * Count the entries in the hash table, by scanning through the hash table.
   * This is used for integrity checks.
   */
  public long calcEntryCount() {
    long count = 0;
    for (Entry e : entries) {
      while (e != null) {
        count++;
        e = e.another;
      }
    }
    return count;
  }

  /**
   * Entry table used by the iterator.
   */
  public Entry<K, V>[] getEntries() {
    return entries;
  }

  /**
   * Lock of a segment and its number of entries, guarded by the lock. Padded, so the locks
   * and sizes of different segments are not in the same cache line: the segments are
   * allocated one after the other, each one is written by every insert and removal in it.
   */
  @SuppressWarnings("unused")
  static final class Segment extends StampedLock {
    long size;
    /** Check the total size when the segment grows above, see {@link #checkExpand(int)} */
    long checkSize;
    long p1, p2, p3, p4, p5, p6, p7;
  }

}
