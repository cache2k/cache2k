// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.cache2k.pinpoint.Await.waitFor;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.CacheClosedException;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.StampedLock;
import static org.cache2k.pinpoint.Await.joinThread;
import static org.junit.Assume.assumeTrue;

/**
 * @author Jens Wilke
 */
@SuppressWarnings({"rawtypes", "unchecked"})
@Category(FastTests.class)
public class StampedHashTest {

  /**
   * Test expansion and possible integer overflow when calculating maxfill
   *
   * @see <a href="https://github.com/cache2k/cache2k/issues/111">GH#111</a>
   */
  @Test
  public void testExpansion() {
    StampedHash ht = new StampedHash(null);
    for (int i = 0; i < 20; i++) {
      ht.runTotalLocked(() -> {
        ht.rehash();
        return null;
      });
      assertThat(ht.getSegmentMaxFill() >= 0).isTrue();
    }
  }

  /**
   * Keys with the same hash code share a bucket. Which keys of a test collide depends on the
   * table size, so cover the chain deterministically.
   */
  @Test
  public void collisionChain() {
    StampedHash<String, Object> ht = new StampedHash<>(null);
    Entry<String, Object> a = new ObjKeyEntry<>("a", HASH);
    Entry<String, Object> b = new ObjKeyEntry<>("b", HASH);
    Entry<String, Object> c = new ObjKeyEntry<>("c", HASH);
    for (Entry<String, Object> e : new Entry[]{a, b, c}) {
      assertThat(ht.insertWithinLock(e, HASH, HASH)).isSameAs(e);
    }
    assertThat(ht.insertWithinLock(new ObjKeyEntry<>(new String("a"), HASH), HASH, HASH)).isSameAs(a);
    assertThat(ht.lookup(new String("a"), HASH, HASH)).isSameAs(a);
    assertThat(ht.removeWithinLock(b, HASH)).isTrue();
    assertThat(ht.removeWithinLock(b, HASH)).isFalse();
    assertThat(ht.remove(a)).isTrue();
    assertThat(ht.remove(a)).isFalse();
    assertThat(ht.removeWithinLock(c, HASH)).isTrue();
    assertThat(ht.calcEntryCount()).isEqualTo(0);
  }

  /**
   * A remove after close, e.g. by an expiry that races with closing the cache.
   */
  @Test
  public void removeAfterClose() {
    Cache<Object, Object> cache = Cache2kBuilder.forUnknownTypes().build();
    try {
      StampedHash<String, Object> ht = new StampedHash<>(cache);
      Entry<String, Object> a = new ObjKeyEntry<>("a", HASH);
      ht.insertWithinLock(a, HASH, HASH);
      ht.close();
      assertThatThrownBy(() -> ht.remove(a))
        .isInstanceOf(CacheClosedException.class)
        .hasMessageContaining(cache.getName());
    } finally {
      cache.close();
    }
  }

  /**
   * A lookup that misses while another thread inserts the key cannot validate its optimistic
   * read; it takes the read lock and finds the entry. Concurrent tests get there only by chance.
   */
  @Test
  public void lookupWithReadLockDuringInsert() throws Exception {
    StampedHash<String, Object> ht = new StampedHash<>(null);
    Entry<String, Object> b = new ObjKeyEntry<>("b", HASH);
    Entry<String, Object> a = new ObjKeyEntry<>("a", HASH);
    ht.insertWithinLock(b, HASH, HASH);
    assertThat(lookupWhileWriteLocked(ht, "a", () -> ht.insertWithinLock(a, HASH, HASH)))
      .isSameAs(a);
    assertThat(lookupWhileWriteLocked(ht, "x", () -> { })).isNull();
  }

  /**
   * Hold the write lock of the segment until a lookup in another thread waits for the read lock,
   * so its optimistic read is invalid for sure, then run the update and release the lock.
   */
  private static Entry<String, Object> lookupWhileWriteLocked(StampedHash<String, Object> ht,
                                                              String key, Runnable update)
    throws Exception {
    StampedLock lock = ht.lockSegment(HASH);
    AtomicReference<Entry<String, Object>> result = new AtomicReference<>();
    Thread thread = new Thread(() -> result.set(ht.lookup(key, HASH, HASH)));
    try {
      thread.start();
      waitFor("lookup waits for segment lock", () -> {
        assertThat(thread.isAlive()).isTrue();
        return thread.getState() == Thread.State.WAITING;
      });
      update.run();
    } finally {
      ht.unlockSegment(lock);
    }
    joinThread(thread);
    return result.get();
  }

  private static final int HASH = 4711;

  /**
   * Insert and expansion after close, e.g. by a put that races with closing the cache.
   */
  @Test
  public void insertAndRehashAfterClose() {
    Cache<Object, Object> cache = Cache2kBuilder.forUnknownTypes().build();
    try {
      StampedHash<String, Object> ht = new StampedHash<>(cache);
      ht.close();
      assertThatThrownBy(() -> ht.insertWithinLock(new ObjKeyEntry<>("a", HASH), HASH, HASH))
        .isInstanceOf(CacheClosedException.class);
      assertThatThrownBy(ht::rehash).isInstanceOf(CacheClosedException.class);
    } finally {
      cache.close();
    }
  }

  /**
   * The table expands by the total number of entries against the load limit, not by the
   * fullest segment: after the inserts it is large enough, and not more than one doubling
   * larger than needed. The check of a segment is deferred by an eighth of its share, so
   * the total may be a little above the limit.
   */
  @Test
  public void expansionByTotalSize() {
    for (int n : new int[]{10_000, 100_000}) {
      StampedHash<Integer, Object> ht = new StampedHash<>(null);
      for (int i = 0; i < n; i++) {
        int hc = i * 0x9E3779B9;
        StampedLock l = ht.lockSegment(hc);
        try {
          ht.insertWithinLock(new ObjKeyEntry<>(i, hc), hc, hc);
        } finally {
          ht.unlockSegment(l);
        }
        ht.checkExpand(hc);
      }
      long capacity = ht.getEntryCapacity();
      assertThat((long) n).as("not expanded too early, %d entries", n)
        .isGreaterThan(ht.entryCapacity(ht.getTableLength() / 2));
      assertThat((long) n).as("expanded, %d entries", n).isLessThanOrEqualTo(capacity * 9 / 8 + 1);
    }
  }

  /**
   * A new table has few segments. Writers that wait for a segment lock double them, after an
   * insert, up to the maximum by the number of CPUs.
   */
  @Test
  public void segmentsGrowOnContention() throws Exception {
    assumeTrue(StampedHash.MAX_LOCK_SEGMENTS > StampedHash.INITIAL_LOCK_SEGMENTS);
    StampedHash<Integer, Object> ht = new StampedHash<>(null);
    assertThat(ht.getSegmentCount()).isEqualTo(StampedHash.INITIAL_LOCK_SEGMENTS);
    for (int i = 0; i < StampedHash.GROW_AFTER_CONTENDED; i++) {
      writeWhileLocked(ht);
    }
    assertThat(ht.getSegmentCount()).as("grows after the operation")
      .isEqualTo(StampedHash.INITIAL_LOCK_SEGMENTS);
    ht.checkExpand(HASH);
    assertThat(ht.getSegmentCount()).isEqualTo(StampedHash.INITIAL_LOCK_SEGMENTS * 2);
    ht.growSegments(true);
    assertThat(ht.getSegmentCount()).as("a second thread that saw the request grows once")
      .isEqualTo(StampedHash.INITIAL_LOCK_SEGMENTS * 2);
  }

  /** A write in another thread waits for the segment lock held by this thread */
  private static void writeWhileLocked(StampedHash<Integer, Object> ht) throws Exception {
    StampedLock lock = ht.lockSegment(HASH);
    Thread thread = new Thread(() -> ht.unlockSegment(ht.lockSegment(HASH)));
    try {
      thread.start();
      waitFor("write waits for segment lock", () -> {
        assertThat(thread.isAlive()).isTrue();
        return thread.getState() == Thread.State.WAITING;
      });
    } finally {
      ht.unlockSegment(lock);
    }
    joinThread(thread);
  }

  /**
   * The sizes of the segments are counted anew when they grow, also the uncounted entries of a
   * subclass, and every entry is found afterwards. Stops at the maximum.
   */
  @Test
  public void growKeepsCounts() {
    StampedHash<Integer, Object> ht = new StampedHash<Integer, Object>(null) {
      @Override
      protected boolean isUncountedWithGlobalLock(Entry<Integer, Object> e) {
        return e.getKey() % 3 == 0;
      }
    };
    int n = 1000;
    for (int i = 0; i < n; i++) {
      int hc = i * 0x9E3779B9;
      StampedLock l = ht.lockSegment(hc);
      try {
        ht.insertWithinLock(new ObjKeyEntry<>(i, hc), hc, hc);
        if (i % 3 == 0) {
          ht.countUncountedWithinLock(hc, 1);
        }
      } finally {
        ht.unlockSegment(l);
      }
      ht.checkExpand(hc);
    }
    long uncounted = (n + 2) / 3;
    while (ht.getSegmentCount() < StampedHash.MAX_LOCK_SEGMENTS) {
      ht.growSegments(false);
      assertThat(ht.getSize()).isEqualTo(n - uncounted);
      assertThat(ht.runTotalLocked(ht::getUncountedWithGlobalLock)).isEqualTo(uncounted);
      assertThat(ht.getSegmentMaxFill())
        .isEqualTo(ht.getEntryCapacity() / ht.getSegmentCount());
      assertThat(ht.getTableLength()).as("a bucket in one segment")
        .isGreaterThanOrEqualTo(ht.getSegmentCount() * 4);
    }
    ht.growSegments(false);
    assertThat(ht.getSegmentCount()).isEqualTo(StampedHash.MAX_LOCK_SEGMENTS);
    for (int i = 0; i < n; i++) {
      int hc = i * 0x9E3779B9;
      assertThat(ht.lookup(i, hc, hc)).isNotNull();
      StampedLock l = ht.lockSegment(hc);
      try {
        if (i % 3 == 0) {
          ht.countUncountedWithinLock(hc, -1);
        }
      } finally {
        ht.unlockSegment(l);
      }
    }
    assertThat(ht.getSize()).isEqualTo(n);
    ht.runTotalLocked(() -> { ht.clearWhenLocked(); return null; });
    assertThat(ht.getSize()).isZero();
    assertThat(ht.getSegmentCount()).as("kept").isEqualTo(StampedHash.MAX_LOCK_SEGMENTS);
  }

  /** An empty table grows with the segments, so a bucket is in one segment only */
  @Test
  public void growExpandsSmallTable() {
    StampedHash<Integer, Object> ht = new StampedHash<>(null);
    while (ht.getSegmentCount() < StampedHash.MAX_LOCK_SEGMENTS) {
      ht.growSegments(false);
      assertThat(ht.getTableLength()).isGreaterThanOrEqualTo(ht.getSegmentCount() * 4);
    }
  }

  /**
   * A writer that waited for a lock of the replaced segments during the grow takes the lock
   * again in the new segments.
   */
  @Test
  public void writerWaitingDuringGrowRetries() throws Exception {
    assumeTrue(StampedHash.MAX_LOCK_SEGMENTS > StampedHash.INITIAL_LOCK_SEGMENTS);
    StampedHash<Integer, Object> ht = new StampedHash<>(null);
    StampedLock lock = ht.lockSegment(HASH);
    AtomicReference<StampedLock> taken = new AtomicReference<>();
    Thread thread = new Thread(() -> {
      StampedLock l = ht.lockSegment(HASH);
      taken.set(l);
      ht.unlockSegment(l);
    });
    Thread grow = new Thread(() -> ht.growSegments(false));
    try {
      grow.start();
      waitFor("grow waits for segment lock", () -> {
        assertThat(grow.isAlive()).isTrue();
        return grow.getState() == Thread.State.WAITING;
      });
      thread.start();
      waitFor("write waits for segment lock", () -> {
        assertThat(thread.isAlive()).isTrue();
        return thread.getState() == Thread.State.WAITING;
      });
    } finally {
      ht.unlockSegment(lock);
    }
    joinThread(grow);
    joinThread(thread);
    assertThat(ht.getSegmentCount()).isEqualTo(StampedHash.INITIAL_LOCK_SEGMENTS * 2);
    assertThat(taken.get()).as("lock of the new segments").isNotSameAs(lock);
  }

}
