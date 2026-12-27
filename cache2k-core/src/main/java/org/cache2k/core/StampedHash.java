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

  /**
   * The table has at least this many slots per segment. At least one: two writers of one
   * bucket must hold the same segment lock. More, so the chains of a segment spread.
   */
  private static final int MIN_SLOTS_PER_SEGMENT = 4;

  /** At most this many lock segments, independent of the number of CPUs */
  static final int MAX_LOCK_SEGMENTS = 256;

  /**
   * Lock segments of a new table. A segment is padded to its own cache line, many caches are
   * used by one thread each. The segments grow with the threads, see {@link #segmentTarget}.
   */
  static final int INITIAL_LOCK_SEGMENTS = 1;

  /**
   * Counts clear and close operation on the hash.
   * Needed for the iterator to detect the need for an abort.
   */
  private volatile int clearOrCloseCount = 0;

  /**
   * Share of one segment of the entry capacity of the table. A segment above its share
   * triggers the check of the total size, see {@link #checkExpand(int, int)}. Although there are
   * concurrent updates/reads this field does not need to be volatile, since expansion occurs
   * very seldom.
   */
  private long segmentShare;

  private Entry<K, V>[] entries;
  /**
   * The lock of each segment, together with its size. Replaced by a larger array when the
   * segments grow, see {@link #growSegments(int)}. Volatile, so the new segments are published
   * safely; a thread that took a lock of the old array sees the replacement and tries again.
   */
  private volatile Segment[] locks;

  /**
   * Peak of the readers holding the read lock of a segment in a lookup that fell back to it,
   * see {@link #lookupWithReadLock}. Written by the readers without exclusion, only when it
   * rises, a lost update costs nothing.
   */
  private int readerPeak;

  /** Cache reference, only used for CacheClosedException */
  private final Cache<?, ?> maybeClosedCache;

  /**
   * @param cache Cache reference only needed for the cache name in case of an exception
   */
  public StampedHash(Cache<?, ?> cache) {
    maybeClosedCache = cache;
  }

  {
    locks = newSegments(INITIAL_LOCK_SEGMENTS);
    initArray();
  }

  private static Segment[] newSegments(int n) {
    Segment[] a = new Segment[n];
    for (int i = 0; i < n; i++) {
      a[i] = new Segment();
    }
    return a;
  }

  @SuppressWarnings("unchecked")
  private void initArray() {
    int len = Math.max(INITIAL_HASH_SIZE, locks.length * MIN_SLOTS_PER_SEGMENT);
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

  /** For testing */
  int getSegmentCount() {
    return locks.length;
  }

  /** The largest peak of readers in the read lock fallback of a segment */
  public int getReaderPeak() {
    return readerPeak;
  }

  private void calcMaxFill() {
    Segment[] locks = this.locks;
    segmentShare = getEntryCapacity() / locks.length;
    for (Segment l : locks) {
      l.checkSize = segmentShare;
    }
  }

  /**
   * Lookup the entry in the hash table and return it. First tries an optimistic read.
   */
  public Entry<K, V> lookup(K key, int hash, long keyValue) {
    Segment[] locks = this.locks;
    StampedLock l = locks[hash & (locks.length - 1)];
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
        if (l.validate(stamp) && locks == this.locks) { return null; }
        break;
      }
      if (e.hashCode == keyValue && keyObjIsEqual(key, e)) {
        return e;
      }
      e = e.another;
    }
    return lookupWithReadLock(key, hash, keyValue);
  }

  private Entry<K, V> lookupWithReadLock(K key, int hash, long keyValue) {
    Segment[] locks;
    Segment l;
    long stamp;
    for (;;) {
      locks = this.locks;
      l = locks[hash & (locks.length - 1)];
      stamp = l.readLock();
      if (locks == this.locks) {
        break;
      }
      l.unlockRead(stamp);
    }
    int readers = l.getReadLockCount();
    if (readers > readerPeak) {
      readerPeak = readers;
    }
    try {
      Entry<K, V>[] tab = entries;
      if (tab == null) {
        throw new CacheClosedException(maybeClosedCache);
      }
      Entry<K, V> e = tab[hash & (tab.length - 1)];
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
    segment(hash).size++;
    return e;
  }

  /**
   * Checks whether expansion is needed and expand when {@link #insertWithinLock(Entry, int, long)}
   * is used. No lock may be hold when calling this method, since the table must be locked
   * completely using the proper lock order. First the segments: grown to the target from the
   * writers and the readers, see {@link #segmentTarget}.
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
   *
   * @param writers the peak of the threads inserting at the same time, from the eviction
   */
  public void checkExpand(int hash, int writers) {
    int target = segmentTarget(writers, readerPeak);
    if (target > locks.length) {
      growSegments(target);
    }
    Segment s = segment(hash);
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

  private Segment segment(int hash) {
    Segment[] locks = this.locks;
    return locks[hash & (locks.length - 1)];
  }

  /**
   * Segments for the threads: {@code (writers + readers / 2) × 2}, a power of two, at most
   * {@value #MAX_LOCK_SEGMENTS}. Writers are the peak of the inserts in flight, readers the
   * peak of the readers that fell back to the read lock of a segment. Readers count half: they
   * only wait when a write meets their miss, a peak from an occasional writer raises the
   * segments by half of it. Factor 2: threads in as many segments still meet. Counts of
   * threads, not of contention, so the segments do not creep up to the maximum: a count of
   * the writers that waited for a lock grew to the maximum within 100 ms with one writer,
   * which waited for readers in the fallback.
   */
  static int segmentTarget(int writers, int readers) {
    long t = ((long) writers + readers / 2) * 2;
    if (t >= MAX_LOCK_SEGMENTS) {
      return MAX_LOCK_SEGMENTS;
    }
    return t <= 1 ? 1 : Integer.highestOneBit((int) t - 1) << 1;
  }

  /**
   * Take the write lock of the segment of the hash, release it with {@link #unlockSegment}.
   */
  public StampedLock lockSegment(int hash) {
    for (;;) {
      Segment[] locks = this.locks;
      Segment s = locks[hash & (locks.length - 1)];
      long stamp = s.writeLock();
      if (locks != this.locks) {
        s.unlockWrite(stamp);
        continue;
      }
      return s;
    }
  }

  /** Release the lock taken by {@link #lockSegment(int)} */
  public void unlockSegment(StampedLock l) {
    l.tryUnlockWrite();
  }

  /**
   * Remove existing entry from the hash.
   *
   * @return true, if entry was found and removed.
   */
  public boolean remove(Entry<K, V> e) {
    int hash = spreadHashFromEntry(e.hashCode);
    StampedLock l = lockSegment(hash);
    try {
      Entry<K, V> f; Entry<K, V>[] tab = entries;
      if (tab == null) {
        throw new CacheClosedException(maybeClosedCache);
      }
      int n = tab.length, mask = n - 1, idx = hash & (mask);
      f = tab[idx];
      if (f == e) {
        tab[idx] = f.another;
        segment(hash).size--;
        return true;
      }
      while (f != null) {
        Entry<K, V> another = f.another;
        if (another == e) {
          f.another = another.another;
          segment(hash).size--;
          return true;
        }
        f = another;
      }
    } finally {
      unlockSegment(l);
    }
    return false;
  }

  public boolean removeWithinLock(Entry<K, V> e, int hash) {
    Entry<K, V> f; Entry<K, V>[] tab = entries;
    if (tab == null) {
      throw new CacheClosedException(maybeClosedCache);
    }
    int n = tab.length, mask = n - 1, idx = hash & (mask);
    f = tab[idx];
    if (f == e) {
      tab[idx] = f.another;
      segment(hash).size--;
      return true;
    }
    while (f != null) {
      Entry<K, V> another = f.another;
      if (another == e) {
        f.another = another.another;
        segment(hash).size--;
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
   * Count an entry of the segment of the hash that is not counted in the size of the cache,
   * e.g. a stub, or one that is counted again. The entry stays in the table. The segment lock
   * is held.
   */
  protected void countUncountedWithinLock(int hash, int delta) {
    Segment s = segment(hash);
    s.uncounted += delta;
    assert s.uncounted >= 0;
  }

  /**
   * The entry is not counted in the size of the cache, see
   * {@link #countUncountedWithinLock(int, int)}. Called with all segment locks held, when the
   * segments grow and their counts are taken anew.
   */
  protected boolean isUncountedWithGlobalLock(Entry<K, V> e) {
    return false;
  }

  /**
   * Grow the segments to the target in one step, all locks held, and count the entries of each
   * new segment anew: a grow locks everything and visits every entry, doubling from 1 to 64
   * would do that six times. No lock may be held, the old locks are released only after the
   * new ones are published, a thread that waits for one of them sees the new array and tries
   * again. Threads that saw the same target at the same time grow once.
   *
   * @param target a power of two, at most {@link #MAX_LOCK_SEGMENTS}
   */
  void growSegments(int target) {
    assert Integer.bitCount(target) == 1 && target <= MAX_LOCK_SEGMENTS;
    long[] stamps = lockAll();
    Segment[] old = locks;
    try {
      Entry<K, V>[] tab = entries;
      if (old.length >= target || tab == null) {
        return;
      }
      Segment[] grown = newSegments(target);
      while (entries.length < grown.length * MIN_SLOTS_PER_SEGMENT) {
        rehash();
      }
      tab = entries;
      int mask = grown.length - 1;
      for (Entry<K, V> e : tab) {
        for (; e != null; e = e.another) {
          Segment s = grown[spreadHashFromEntry(e.hashCode) & mask];
          s.size++;
          if (isUncountedWithGlobalLock(e)) {
            s.uncounted++;
          }
        }
      }
      locks = grown;
      calcMaxFill();
    } finally {
      for (int i = 0; i < old.length; i++) {
        old[i].unlockWrite(stamps[i]);
      }
    }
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
    for (;;) {
      Segment[] locks = this.locks;
      int sn = locks.length;
      long[] stamps = new long[sn];
      for (int i = 0; i < sn; i++) {
        stamps[i] = locks[i].writeLock();
      }
      if (locks == this.locks) {
        return stamps;
      }
      for (int i = 0; i < sn; i++) {
        locks[i].unlockWrite(stamps[i]);
      }
    }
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
   * {@link #countUncountedWithinLock(int, int)}. Uses locking to read the latest changes and
   * consistent long values for 32 bit systems. May not be called when lock is held.
   */
  public long getSize() {
    for (;;) {
      Segment[] locks = this.locks;
      long sum = 0;
      for (Segment s : locks) {
        long stamp = s.tryOptimisticRead();
        long v = s.size - s.uncounted;
        if (!s.validate(stamp)) {
          stamp = s.readLock();
          v = s.size - s.uncounted;
          s.unlockRead(stamp);
        }
        sum += v;
      }
      if (locks == this.locks) {
        return sum;
      }
    }
  }

  /**
   * Number of hash table entries not counted in the size, all segments are locked.
   */
  public long getUncountedWithGlobalLock() {
    long sum = 0;
    for (Segment s : locks) {
      sum += s.uncounted;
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
      l.uncounted = 0;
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
    /** Entries in {@link #size} not counted in the size of the cache */
    long uncounted;
    /** Check the total size when the segment grows above, see {@link #checkExpand(int, int)} */
    long checkSize;
    long p1, p2, p3, p4, p5;
  }

}
