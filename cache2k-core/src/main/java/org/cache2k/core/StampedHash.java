// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheClosedException;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.locks.StampedLock;
import java.util.function.Supplier;

/**
 * Simple concurrent hash table implementation using optimistic locking
 * via StampedLock for the segments locks.
 *
 * @author Jens Wilke
 */
@SuppressWarnings({"WeakerAccess", "rawtypes"})
public class StampedHash<K, V> extends HashTable<K, V> {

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
  @Override
  public Entry<K, V> lookup(K key, int hash, long keyValue) {
    Segment l = segment(hash);
    long stamp = l.tryOptimisticRead();
    Entry<K, V> e = find(first(hash), key, keyValue);
    if (e != null) {
      return e;
    }
    return lookupMiss(key, hash, keyValue, l, stamp);
  }

  /** The first entry of the bucket of the hash, without lock */
  private @Nullable Entry<K, V> first(int hash) {
    Entry<K, V>[] tab = table();
    return tab[hash & (tab.length - 1)];
  }

  /**
   * The entry of the key in the chain from {@code e}, {@code null} if none. Static, so its
   * locals take the short instructions and it stays within 35 bytes of bytecode.
   */
  private static <K, V> @Nullable Entry<K, V> find(@Nullable Entry<K, V> e, K key,
                                                   long keyValue) {
    for (; e != null; e = e.another) {
      if (e.hashCode == keyValue && keyObjIsEqual(key, e)) {
        return e;
      }
    }
    return null;
  }

  private Entry<K, V>[] table() {
    Entry<K, V>[] tab = entries;
    if (tab == null) {
      throw new CacheClosedException(maybeClosedCache);
    }
    return tab;
  }

  /**
   * Not found without lock: valid if no writer came between, else again with the read lock. A
   * lock of a replaced array validates, but does not keep writers away; checked by the identity
   * of the lock, a grow creates new ones: keeping the array for a comparison made it live across
   * the probe, the JIT spilled the values of the hit path.
   */
  private @Nullable Entry<K, V> lookupMiss(K key, int hash, long keyValue, Segment l,
                                           long stamp) {
    if (l.validate(stamp) && segment(hash) == l) {
      return null;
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
      Entry<K, V> e = first(hash);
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
   * stored in {@link Entry#hashCode}: the null check first saves the call of
   * {@link Entry#getKeyObj()}, a type check of the entry class per probed entry, one branch and
   * about 5 instructions per hit, {@code Integer} {@code getHit} +5% (10k entries); the key of
   * an object key cache is never null, its path is unchanged.
   */
  private static boolean keyObjIsEqual(@Nullable Object key, Entry e) {
    Object ek;
    return key == null || (ek = e.getKeyObj()) == key || (ek.equals(key));
  }

  @Override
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
  @Override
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

  Segment segment(int hash) {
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

  @Override
  public void lockSegment(int hash) {
    for (;;) {
      Segment[] locks = this.locks;
      Segment s = locks[hash & (locks.length - 1)];
      long stamp = s.writeLock();
      if (locks == this.locks) {
        return;
      }
      s.unlockWrite(stamp);
    }
  }

  /**
   * Release the lock taken by {@link #lockSegment(int)}. The segment of the hash is the locked
   * one: the segments are replaced only with all locks held.
   */
  @Override
  public void unlockSegment(int hash) {
    Segment s = segment(hash);
    assert s.isWriteLocked();
    s.tryUnlockWrite();
  }

  @Override
  public boolean remove(Entry<K, V> e) {
    int hash = spreadHashFromEntry(e.hashCode);
    lockSegment(hash);
    try {
      return removeWithinLock(e, hash);
    } finally {
      unlockSegment(hash);
    }
  }

  @Override
  public boolean removeWithinLock(Entry<K, V> e, int hash) {
    Entry<K, V> f; Entry<K, V>[] tab = entries;
    if (tab == null) {
      throw new CacheClosedException(maybeClosedCache);
    }
    int n = tab.length, mask = n - 1, idx = hash & (mask);
    f = tab[idx];
    if (f == e) {
      tab[idx] = f.another;
      removed(hash);
      return true;
    }
    while (f != null) {
      Entry<K, V> another = f.another;
      if (another == e) {
        f.another = another.another;
        removed(hash);
        return true;
      }
      f = another;
    }
    return false;
  }

  /** An entry left the segment of the hash */
  private void removed(int hash) {
    segment(hash).size--;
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

  @Override
  public int spreadHashFromEntry(long hc) {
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
   * Number of hash table entries, stubs included, see {@link HashTable#getSize()}. Uses locking
   * to read the latest changes and consistent long values for 32 bit systems. May not be
   * called when lock is held.
   */
  @Override
  public long getSize() {
    for (;;) {
      Segment[] locks = this.locks;
      long sum = 0;
      for (Segment s : locks) {
        long stamp = s.tryOptimisticRead();
        long v = s.size;
        if (!s.validate(stamp)) {
          stamp = s.readLock();
          v = s.size;
          s.unlockRead(stamp);
        }
        sum += v;
      }
      if (locks == this.locks) {
        return sum;
      }
    }
  }

  @Override
  public long getSizeWithGlobalLock() {
    long sum = 0;
    for (Segment l : locks) {
      sum += l.size;
    }
    return sum;
  }

  @Override
  public <T> T runTotalLocked(Supplier<T> j) {
    long[] stamps = lockAll();
    try {
      return j.get();
    } finally {
      unlockAll(stamps);
    }
  }

  @Override
  public void clearWhenLocked() {
    for (Segment l : locks) {
      l.size = 0;
    }
    clearOrCloseCount++;
    initArray();
  }

  @Override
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
  @Override
  public void close() {
    clearOrCloseCount++;
    entries = null;
  }

  @Override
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

  @Override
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
    /** Check the total size when the segment grows above, see {@link #checkExpand(int, int)} */
    long checkSize;
    long p0, p1, p2, p3, p4, p5;
  }

}
