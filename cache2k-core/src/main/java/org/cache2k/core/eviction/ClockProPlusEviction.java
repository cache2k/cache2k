// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.jspecify.annotations.Nullable;
import org.cache2k.operation.Weigher;
import org.cache2k.core.Entry;
import org.cache2k.core.IntegrityState;

/**
 * Eviction algorithm inspired from CLOCK Pro with 3 clocks.
 *
 * <p>Uses a static allocation for hot and cold space sizes. No online or dynamic
 * optimization is done yet. However, the hit rate for all measured access traces is better
 * than LRU and resistant to scans.
 *
 * <p>From cache2k version 1.2 to version 1.4 the implementation was simplified and the
 * demotion of hot entries removed. The result achieves similar or better hit rates.
 * Version 2.4 limits the ghost size to 3000 elements. Version 2.6 stops inserting
 * evicted hot entries into ghosts.
 *
 * <p>The Clock-Pro algorithm is explained by the authors in
 * <a href="http://www.ece.eng.wayne.edu/~sjiang/pubs/papers/jiang05_CLOCK-Pro.pdf">CLOCK-Pro:
 * An Effective Improvement of the CLOCK Replacement</a>
 * and <a href="http://www.slideshare.net/huliang64/clockpro">Clock-Pro: An Effective
 * Replacement in OS Kernel</a>.
 *
 * @author Jens Wilke
 */
@SuppressWarnings({"WeakerAccess", "rawtypes"})
public class ClockProPlusEviction extends AbstractEviction {

  static final int MAX_GHOST_ENTRIES = 3_000;
  static final int GHOST_LOAD_PERCENT = 63;
  static final int HOT_MAX_PERCENTAGE = 97;
  static final int HIT_COUNTER_DECREASE_SHIFT = 6;
  static final int GHOST_MAX_PERCENTAGE = 50;

  private long hotHits;
  private long coldHits;
  private long ghostHits;

  private long hotRunCnt;
  private long hotScanCnt;
  private long coldRunCnt;
  private long coldScanCnt;

  private int coldSize;
  private int hotSize;

  private Entry handCold;
  private Entry handHot;

  private Ghost[] ghosts;
  /** See {@link #ghostSlot(int)}, 32 minus the bits of the table length */
  private int ghostShift;
  private final Ghost ghostHead = new Ghost().shortCircuit();
  private int ghostSize = 0;
  private long hotMax = Long.MAX_VALUE;
  private long ghostMax = MAX_GHOST_ENTRIES;

  public ClockProPlusEviction(HeapCacheForEviction heapCache, InternalEvictionListener listener,
                              long maxSize, Weigher weigher, long maxWeight,
                              boolean noChunking) {
    super(heapCache, listener, maxSize, weigher, maxWeight, noChunking);
    coldSize = 0;
    hotSize = 0;
    handCold = null;
    handHot = null;
    ghosts = new Ghost[4];
    ghostShift = 32 - 2;
  }

  /**
   * Slot of a ghost: the upper bits of the hash times the golden ratio. {@link Entry#intHash()}
   * is the key itself for int keys, and the segments split the entries by its lowest bits, so
   * the lowest bits of a segment are all the same. The upper bits of the product depend on all
   * bits of the hash, the lowest bits of a product only on the lowest bits of the hash.
   */
  private int ghostSlot(int hash) {
    return (hash * 0x9E3779B9) >>> ghostShift;
  }

  private long sumUpListHits(Entry e) {
    if (e == null) { return 0; }
    long cnt = 0;
    Entry head = e;
    do {
      cnt += e.hitCnt;
      e = e.next;
    } while (e != head);
    return cnt;
  }

  public long getHotMax() {
    return hotMax;
  }

  public long getGhostMax() {
    return ghostMax;
  }

  /**
   * Updates hot max based on current size. This is called when eviction
   * kicks in so current size is the maximum size this cache should reach
   * regardless whether we use entry capacity or weigher to limit the size.
   */
  @Override
  protected void updateHotMax() {
    hotMax = getSize() * HOT_MAX_PERCENTAGE / 100;
    ghostMax = getSize() * GHOST_MAX_PERCENTAGE / 100 + 1;
    ghostMax = Math.min(MAX_GHOST_ENTRIES, ghostMax);
    trimGhostSize();
  }

  @Override
  protected long removeAllFromReplacementList() {
    Entry e, head;
    int count = 0;
    e = head = handCold;
    long hits = 0;
    if (e != null) {
      do {
        hits += e.hitCnt;
        Entry next = e.prev;
        e.removedFromList();
        count++;
        e = next;
      } while (e != head);
      coldHits += hits;
    }
    handCold = null;
    coldSize = 0;
    e = head = handHot;
    if (e != null) {
      hits = 0;
      do {
        hits += e.hitCnt;
        Entry next = e.prev;
        e.removedFromList();
        count++;
        e = next;
      } while (e != head);
      hotHits += hits;
    }
    handHot = null;
    hotSize = 0;
    return count;
  }

  /**
   * Track the entry on the ghost list and call the usual remove procedure.
   */
  @Override
  public void removeFromReplacementListOnEvict(Entry e) {
    if (!e.isHot()) {
      insertCopyIntoGhosts(e);
    }
    removeFromReplacementList(e);
  }

  /**
   * Remove, expire or eviction of an entry happens. Remove the entry from the
   * replacement list data structure.
   *
   * <p>Why don't generate ghosts here? If the entry is removed because of
   * a programmatic remove or expiry we should not occupy any resources.
   * Removing and expiry may also take place when no eviction is needed at all,
   * which happens when the cache size did not hit the maximum yet. Producing ghosts
   * would add additional overhead, when it is not needed.
   */
  @Override
  protected void removeFromReplacementList(Entry e) {
    if (e.isHot()) {
      hotHits += e.hitCnt;
      handHot = Entry.removeFromCyclicList(handHot, e);
      hotSize--;
    } else {
      coldHits += e.hitCnt;
      handCold = Entry.removeFromCyclicList(handCold, e);
      coldSize--;
    }
  }

  private void insertCopyIntoGhosts(Entry e) {
    int hc = e.intHash();
    Ghost g = lookupGhost(hc);
    if (g != null) {
      Ghost.moveToFront(ghostHead, g);
      return;
    }
    g = trimGhostSize();
    if (g == null) {
      g = new Ghost();
    }
    g.hash = hc;
    insertGhost(g, hc);
    Ghost.insertInList(ghostHead, g);
  }

  /**
   * Reduce ghost size to fit maximum size.
   *
   * @return A removed ghost to reuse the object for insert
   */
  private Ghost trimGhostSize() {
    Ghost g = null;
    while (ghostSize >= getGhostMax()) {
      g = ghostHead.prev;
      Ghost.removeFromList(g);
      boolean f = removeGhost(g, g.hash);
      assert f;
    }
    return g;
  }

  public long getSize() {
    return hotSize + coldSize;
  }

  @Override
  protected void insertIntoReplacementList(Entry e) {
    Ghost g = lookupGhost(e.intHash());
    if (g != null) {
      /*
       * don't remove ghosts here, save object allocations.
       * removeGhost(g, g.hash);  Ghost.removeFromList(g);
       */
      ghostHits++;
    }
    e.setIdleStamp(insertIdleStamp);
    if (g != null || (coldSize == 0 && hotSize < getHotMax())) {
      e.setHot(true);
      hotSize++;
      handHot = Entry.insertIntoTailCyclicList(handHot, e);
      return;
    }
    assert !e.isHot();
    coldSize++;
    handCold = Entry.insertIntoTailCyclicList(handCold, e);
  }

  /**
   * Find idle candidate.
   *
   * Idle scanning does scan on the bigger clock first, which is typically
   * the hot clock, because entries are sitting in the cache for the longest time.
   */
  protected @Nullable Entry findIdleCandidate(int maxScan) {
    if (hotSize > coldSize) {
      return findIdleInHot(maxScan);
    }
    if (coldSize > 0) {
      return findEvictionCandidate();
    }
    return null;
  }

  /**
   * The eviction steps over an entry and sets its hit counter. The idle scan needs to stamp it
   * again before it may evict it, the hits since its last idle scan are gone.
   */
  private void stepOver(Entry e, long hits) {
    e.hitCnt = hits;
    e.clearIdleStamp();
  }

  /**
   * Scan the hot clock for an idle entry: its last idle scan or insert is at least one idle
   * scan time ago, and it had no hits since. Due entries with hits and entries without a
   * stamp are stamped and their hit counter is reset. The scan stops at the first entry that
   * is not due: the entries after it were stamped later. So an entry is evicted at the earliest
   * one idle scan time after its last scan, regardless of entries before it that leave the
   * cache.
   *
   * @return an idle entry, or {@code null} if none was found within {@code maxScan}, or the
   *         scan reached an entry that is not due. The hand may wrap around within one call,
   *         an entry that was just stamped is not due and never returned (GitHub issue #206).
   */
  protected @Nullable Entry findIdleInHot(int maxScan) {
    hotRunCnt++;
    int initialMaxScan = maxScan;
    Entry hand = handHot;
    while (maxScan-- > 0) {
      if (hand.hasIdleStamp()) {
        if (!isIdleDue(hand)) {
          hotScanCnt += initialMaxScan - maxScan - 1;
          handHot = hand;
          return null;
        }
        if (hand.hitCnt == 0) {
          handHot = hand.next;
          hotScanCnt += initialMaxScan - maxScan;
          return hand;
        }
      }
      hand.hitCnt = 0;
      hand.setIdleStamp(idleStamp);
      hand = hand.next;
    }
    hotScanCnt += initialMaxScan;
    handHot = hand;
    return null;
  }

  private Entry runHandHot() {
    assert (hotSize > 0);
    assert (handHot != null);
    hotRunCnt++;
    Entry hand = handHot;
    Entry coldCandidate = hand;
    long lowestHits = Long.MAX_VALUE;
    long hotHits = this.hotHits;
    int initialMaxScan = (hotSize >> 2) + 1;
    int maxScan = initialMaxScan;
    long decrease =
      ((hand.hitCnt + hand.next.hitCnt) >> HIT_COUNTER_DECREASE_SHIFT) + 1;
    while (maxScan-- > 0) {
      long hitCnt = hand.hitCnt;
      if (hitCnt < lowestHits) {
        lowestHits = hitCnt;
        coldCandidate = hand;
        if (hitCnt == 0) {
          hand = hand.next;
          break;
        }
      }
      if (hitCnt < decrease) {
        hand.hitCnt = 0;
        stepOver(hand, 0);
        hotHits += hitCnt;
      } else {
        stepOver(hand, hitCnt - decrease);
        hotHits += decrease;
      }
      hand = hand.next;
    }
    this.hotHits = hotHits;
    long scanCount = initialMaxScan - Math.max(0, maxScan);
    hotScanCnt += scanCount;
    handHot = hand;
    return coldCandidate;
  }

  /**
   * Runs cold hand and in turn hot hand to find eviction candidate.
   */
  @Override
  protected Entry findEvictionCandidate() {
    assert handCold == null || coldSize > 0;
    assert handCold != null || handHot != null;
    Entry hand = handCold;
    if (hotSize > getHotMax() || hand == null) {
      return runHandHot();
    }
    coldRunCnt++;
    int scanCnt = 1;
    assert coldSize > 0;
    if (hand.hitCnt > 0) {
      Entry evictFromHot = null;
      do {
        if (hotSize >= getHotMax() && handHot != null) {
          evictFromHot = runHandHot();
        }
        coldHits += hand.hitCnt;
        Entry e = hand;
        hand = Entry.removeFromCyclicList(e);
        coldSize--;
        assert !e.isHot();
        e.setHot(true);
        stepOver(e, 0);
        hotSize++;
        handHot = Entry.insertIntoTailCyclicList(handHot, e);
        if (evictFromHot != null) {
          coldScanCnt += scanCnt;
          handCold = hand;
          return evictFromHot;
        }
        scanCnt++;
      } while (hand != null && hand.hitCnt > 0);
    }
    coldScanCnt += scanCnt;
    if (hand == null) {
      handCold = null;
      return runHandHot();
    }
    handCold = hand.next;
    return hand;
  }

  @Override
  protected boolean canSplit() {
    return true;
  }

  /**
   * Walk each clock once from its hand and move the entries with the bit set to the target, in
   * the order of the walk. Both keep the order of their entries, their hot or cold state and
   * hit counters, and a hand on the first entry after the old hand. The ghosts move from the
   * oldest to the newest, so their order is kept as well.
   */
  @Override
  protected void splitEntriesInLock(AbstractEviction target, int bit) {
    ClockProPlusEviction t = (ClockProPlusEviction) target;
    int n = coldSize;
    Entry e = handCold;
    for (int i = 0; i < n; i++) {
      Entry next = e.next;
      if ((e.intHash() & bit) != 0) {
        handCold = Entry.removeFromCyclicList(handCold, e);
        coldSize--;
        t.handCold = Entry.insertIntoTailCyclicList(t.handCold, e);
        t.coldSize++;
      }
      e = next;
    }
    n = hotSize;
    e = handHot;
    for (int i = 0; i < n; i++) {
      Entry next = e.next;
      if ((e.intHash() & bit) != 0) {
        handHot = Entry.removeFromCyclicList(handHot, e);
        hotSize--;
        t.handHot = Entry.insertIntoTailCyclicList(t.handHot, e);
        t.hotSize++;
      }
      e = next;
    }
    Ghost g = ghostHead.prev;
    while (g != ghostHead) {
      Ghost newer = g.prev;
      if ((g.hash & bit) != 0) {
        Ghost.removeFromList(g);
        boolean removed = removeGhost(g, g.hash);
        assert removed;
        t.insertGhost(g, g.hash);
        Ghost.insertInList(t.ghostHead, g);
      }
      g = newer;
    }
  }

  private int countForeignEntries(Entry head) {
    if (head == null) { return 0; }
    int cnt = 0;
    Entry e = head;
    do {
      if (!ownsEntry(e)) { cnt++; }
      e = e.next;
    } while (e != head);
    return cnt;
  }

  @Override
  protected long getScanCount() {
    assert lock.isHeldByCurrentThread();
    return coldScanCnt + hotScanCnt;
  }

  @Override
  public void checkIntegrity(IntegrityState integrityState) {
    integrityState.checkEquals("ghostSize == countGhostsInHash()", ghostSize, countGhostsInHash())
      .check("checkCyclicListIntegrity(handHot)", Entry.checkCyclicListIntegrity(handHot))
      .check("checkCyclicListIntegrity(handCold)", Entry.checkCyclicListIntegrity(handCold))
      .checkEquals("getCyclicListEntryCount(handHot) == hotSize",
        Entry.getCyclicListEntryCount(handHot), hotSize)
      .checkEquals("getCyclicListEntryCount(handCold) == coldSize",
        Entry.getCyclicListEntryCount(handCold), coldSize)
      .checkEquals("Ghost.listSize(ghostHead) == ghostSize",
        Ghost.listSize(ghostHead), ghostSize)
      .checkEquals("entries of other segments", 0,
        countForeignEntries(handHot) + countForeignEntries(handCold));
  }

  @Override
  public String toStringLocked() {
    return super.toStringLocked() +
      ", coldSize=" + coldSize +
      ", hotSize=" + hotSize +
      ", hotMaxSize=" + getHotMax() +
      ", ghostSize=" + ghostSize +
      ", ghostMaxSize=" + getGhostMax() +
      ", coldHits=" + (coldHits + sumUpListHits(handCold)) +
      ", hotHits=" + (hotHits + sumUpListHits(handHot)) +
      ", ghostHits=" + ghostHits +
      ", coldRunCnt=" + coldRunCnt + // identical to the evictions anyways
      ", coldScanCnt=" + coldScanCnt +
      ", hotRunCnt=" + hotRunCnt +
      ", hotScanCnt=" + hotScanCnt;
  }

  private Ghost lookupGhost(int hash) {
    Ghost e = ghosts[ghostSlot(hash)];
    while (e != null) {
      if (e.hash == hash) {
        return e;
      }
      e = e.another;
    }
    return null;
  }

  private void insertGhost(Ghost e2, int hash) {
    Ghost[] tab = ghosts;
    int n = tab.length;
    int idx = ghostSlot(hash);
    e2.another = tab[idx];
    tab[idx] = e2;
    ghostSize++;
    int maxFill = n * GHOST_LOAD_PERCENT / 100;
    if (ghostSize > maxFill) {
      expand();
    }
  }

  private void expand() {
    Ghost[] tab = ghosts;
    int n = tab.length;
    Ghost[] newTab = new Ghost[n * 2];
    ghostShift--;
    for (Ghost g : tab) {
      while (g != null) {
        int idx = ghostSlot(g.hash);
        Ghost next = g.another;
        g.another = newTab[idx];
        newTab[idx] = g;
        g = next;
      }
    }
    ghosts = newTab;
  }

  private boolean removeGhost(Ghost g, int hash) {
    Ghost[] tab = ghosts;
    int idx = ghostSlot(hash);
    Ghost e = tab[idx];
    if (e == g) {
      tab[idx] = e.another;
      ghostSize--;
      return true;
    } else {
      while (e != null) {
        Ghost another = e.another;
        if (another == g) {
          e.another = another.another;
          ghostSize--;
          return true;
        }
        e = another;
      }
    }
    return false;
  }

  private int countGhostsInHash() {
    int entryCount = 0;
    for (Ghost e : ghosts) {
      while (e != null) {
        entryCount++;
        e = e.another;
      }
    }
    return entryCount;
  }

  /**
   * Ghost representing a entry we have seen and evicted from the cache. We only store
   * the hash to save memory, since holding the key references may cause a size overhead.
   */
  private static class Ghost {

    /** Modified hashcode of the key */
    int hash;
    /** Hash table chain */
    Ghost another;
    /** LRU double linked list */
    Ghost next;
    /** LRU double linked list */
    Ghost prev;

    Ghost shortCircuit() {
      return next = prev = this;
    }

    static void removeFromList(Ghost e) {
      assert e != e.prev;
      assert e.next != e;
      e.prev.next = e.next;
      e.next.prev = e.prev;
      e.next = e.prev = null;
    }

    static void insertInList(Ghost head, Ghost e) {
      e.prev = head;
      e.next = head.next;
      e.next.prev = e;
      head.next = e;
    }

    static void moveToFront(Ghost head, Ghost e) {
      removeFromList(e);
      insertInList(head, e);
    }

    static int listSize(Ghost head) {
      int count = 0;
      Ghost e = head;
      while ((e = e.next) != head) { count++; }
      return count;
    }

  }

}
