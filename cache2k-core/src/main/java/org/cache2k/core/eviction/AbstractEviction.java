// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.jspecify.annotations.Nullable;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.core.Entry;
import org.cache2k.core.ExceptionWrapper;
import org.cache2k.core.IntegerTo16BitFloatingPoint;
import org.cache2k.core.SegmentedEviction;
import org.cache2k.core.internal.InternalCacheCloseContext;
import org.cache2k.api.operation.Weigher;

import java.util.concurrent.locks.StampedLock;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.Supplier;

 /**
 * Base class for different eviction algorithms, implementing statistics counting and
 * chunking.
 *
 * <p>Eviction happens in chunks, to do more work in one thread. Eviction may happen
 * in different threads in parallel, in case lots of concurrent inserts triggers
 * eviction. Theoretically it could be more effective to assign only one thread
 * for eviction and exploit locality and make other threads carrying out insert
 * wait to avoid overflowing the system. Since eviction listeners may be called
 * as well, it is more general useful to run eviction in multiple threads in parallel if needed.
 *
 * <p>An eviction is basically: finding an eviction candidate based on the eviction
 * algorithm {@link #findEvictionCandidate()}, mark entry for processing and call
 * the eviction listener,
 *
 * <p>The eviction segment is its own lock: the write lock of the {@link StampedLock} it
 * extends, not reentrant. The lock state, the counters of the inserts in flight and the fields
 * the lock holder writes are in one object, the acquisition has the line already. The owning
 * thread is only kept with assertions enabled, so that nothing is written for it in
 * production; a second acquisition by the same thread fails with an {@link AssertionError}
 * instead of hanging.
 *
 * @author Jens Wilke
 */
@SuppressWarnings({"WeakerAccess", "SynchronizationOnLocalVariableOrMethodParameter", "unchecked",
  "rawtypes"})
public abstract class AbstractEviction extends StampedLock implements Eviction {

  public static final int MAXIMAL_CHUNK_SIZE = 64;
  public static final long MINIMUM_CAPACITY_FOR_CHUNKING = 1000;

  private final Weigher weigher;
  protected final HeapCacheForEviction heapCache;

  /**
   * A segment splits only while its limit is at least this. A cache of 100 entries gets two
   * segments of 50. Below about 100 entries per segment the hit rate drops on real traces, up
   * to 3 points at 10; accepted when the inserting threads ask for the split.
   */
  public static final long MIN_LIMIT_TO_SPLIT = 52;

  /** At most this many segments, independent of the number of CPUs */
  public static final int MAX_SEGMENTS = 64;

  /**
   * Returned by the selection of an insert that found the lock busy and went ahead without
   * evicting. Not counted as in flight: it was in no locked section.
   */
  public static final Object SKIPPED = new Object() {
    @Override public String toString() { return "SKIPPED"; }
  };

  /** Within the selection: the hash belongs to another segment since a split */
  private static final Object MOVED = new Object();
  private final InternalEvictionListener listener;
  private final boolean noListenerCall;
  private final boolean noChunking;

  /**
   * The router of a segmented eviction that splits its segments, {@code null} otherwise. A
   * call that finds its hash moved to another segment by a split is handed back to it, which
   * routes again, see {@link #owns(int)}.
   */
  private @Nullable SegmentedEviction router;
  /**
   * The segmented eviction this is a segment of, {@code null} for an eviction that is not
   * segmented. Gets a rise of the peak of the inserts in flight, see
   * {@link SegmentedEviction#peakInFlightRaised(int)}.
   */
  private @Nullable SegmentedEviction parent;
  /**
   * The hashes of this segment: {@code (hash & routeMask) == routeIndex}, with {@code depth}
   * bits in the mask. 0 for an eviction that is not split. Guarded by lock, a split changes
   * them.
   */
  private int routeMask;
  private int routeIndex;
  private int depth;
  /** The inserting threads ask for more segments. Guarded by lock. */
  private boolean splitWanted;

  /**
   * Keeps the content of the entries evicted from this segment, they stay in the hash table as
   * stubs, see {@link ColdStorage}. {@code null} without. Only without eviction listener, which
   * would see the entry evicted, and without weigher. Guarded by lock, follows the segment when
   * it splits.
   */
  private @Nullable ColdStorage<?, ?> coldStorage;

  /**
   * Stubs counted in this segment, written with the lock held, see {@link #getStubCount()}. Only
   * the sum over the segments is the number of stubs: a split leaves the count here, stubs of
   * moved keys are counted off in the new segment, which may go below 0; drops are counted off by
   * the segment that processed them.
   */
  private volatile long stubCount;

  /** Marks an entry a clear removed, see {@link #addToColdStorage(Entry)} */
  public static final long CLEARED = Long.MIN_VALUE;

  /**
   * Set when size is reached.
   */
  private long estimatedEntryCapacity = 0;

  /**
   * Number of entries being evicted in one go.
   */
  private int chunkSize = 1;

  /**
   * Size limit in number of entries. Derived from {@link Cache2kConfig#getEntryCapacity()}
   * May be changed during runtime. Guarded by lock.
   */
  protected long maxSize;

  /**
   * Maximum allowed weight.
   * May be changed during runtime. Guarded by lock.
   */
  protected long maxWeight;

  /**
   * This passes on the working chunk array from the last eviction to safe garbage collection.
   * May be changed during runtime. Guarded by lock.
   */
  private Entry[] evictChunkReuse = null;

  /**
   * Inserts that hold an evicted chunk, between {@link #evictEventuallyBeforeInsertOnSegment(int)}
   * and the finish of the chunk. Each takes one entry of its chunk for its own insert, so that
   * entry is no space for a concurrent insert, see {@link #isEvictionNeeded(int)}. Guarded by
   * lock.
   */
  private int insertsWithChunk;

  /** For assertions only, see the class comment */
  private @Nullable Thread owner;
  /** Inserts between their selection and their end, see {@link #insertStarted()} */
  private int inFlight;
  private int peakInFlight;

  private int evictionRunningCount = 0;
  /** Inserts that found the lock busy and did not select, see {@link #SKIPPED} */
  private long skippedCount;
  /** Largest size above the limit seen at a submit, to check the overshoot of the skip */
  private long peakAboveLimit;
  private long newEntryCounter;
  private long removedCnt;
  private long expiredRemovedCnt;
  private long virginRemovedCnt;
  private long evictedCount;
  private long totalWeight;
  private long evictedWeight;
   /**
    * Idle stamp for inserts. Guarded by lock.
    *
    * @see #updateIdleScanClock(int)
    */
   protected int insertIdleStamp;
   /**
    * Idle stamp of the running idle scan. Guarded by lock.
    *
    * @see #evictIdleEntries(int, int)
    */
   protected int idleStamp;
   public AbstractEviction(HeapCacheForEviction heapCache, InternalEvictionListener listener,
                          long maxSize, Weigher weigher, long maxWeight,
                          boolean noChunking) {
    this.weigher = weigher;
    this.heapCache = heapCache;
    this.listener = listener;
    noListenerCall = listener == InternalEvictionListener.NO_OPERATION;

    this.noChunking = noChunking;
    this.maxSize = maxSize;
    this.maxWeight = maxWeight;
  }

  /**
   * Keep the content of evicted entries in a cold storage, called once after the construction,
   * see {@link EvictionFactory}. Ignored with an eviction listener or a weigher.
   */
  void initColdStorage(ColdStorage.Factory factory) {
    if (noListenerCall && weigher == null) {
      coldStorage = factory.create(maxSize);
    }
  }

  @Override
  public boolean hasColdStorage() {
    return coldStorage != null;
  }

  /** For testing: the cold storage of this segment, {@code null} without */
  public @Nullable ColdStorage<?, ?> getColdStorage() {
    return coldStorage;
  }

  /**
   * The storage, typed like the entries passed to it. The eviction is not typed, the entries of
   * one cache share their types.
   */
  @SuppressWarnings("unchecked")
  private <K, V> ColdStorage<K, V> coldStorage() {
    assert coldStorage != null;
    return (ColdStorage<K, V>) coldStorage;
  }

   @Override
  public boolean submitWithoutTriggeringEviction(Entry e, Object pendingEviction) {
    AbstractEviction countedIn = null;
    boolean evictionNeeded = false;
    boolean moved;
    lock();
    try {
      moved = !owns(e.intHash());
      if (!moved) {
        countedIn = endInsertInLock(pendingEviction);
        assert e.isNotYetInsertedInReplacementList();
        insertIntoReplacementList(e);
        assert !e.isRemovedFromReplacementList();
        newEntryCounter++;
        sizeChanged();
        if (weigher == null) {
          long aboveLimit = getSize() - maxSize;
          if (aboveLimit > peakAboveLimit) {
            peakAboveLimit = aboveLimit;
          }
        }
        evictionNeeded = isEvictionNeeded(1);
      }
    } finally {
      unlock();
    }
    if (moved) {
      return router().submitWithoutTriggeringEviction(e, pendingEviction);
    }
    if (countedIn != null) {
      countedIn.endInsertCountedHere();
    }
    return evictionNeeded;
  }

  @Override
  public void removeWithoutTriggeringEviction(Entry e, int reason) {
    boolean moved;
    lock();
    try {
      moved = !owns(e.intHash());
      if (!moved) {
        removeEventually(e, reason);
      }
    } finally {
      unlock();
    }
    if (moved) {
      router().removeWithoutTriggeringEviction(e, reason);
    }
  }

  public final void lock() {
    assert owner != Thread.currentThread() : "eviction lock is not reentrant";
    writeLock();
    assert setOwner();
  }

  /** Acquire the lock if it is free */
  public final boolean tryLock() {
    if (tryWriteLock() == 0) {
      return false;
    }
    assert setOwner();
    return true;
  }

  public final void unlock() {
    assert clearOwner();
    tryUnlockWrite();
  }

  /**
   * For assertions only: without assertions enabled the owner is not kept and this is always
   * false.
   */
  public final boolean isHeldByCurrentThread() {
    return owner == Thread.currentThread();
  }

  private boolean setOwner() {
    owner = Thread.currentThread();
    return true;
  }

  private boolean clearOwner() {
    assert owner == Thread.currentThread() : "unlock by the owner";
    owner = null;
    return true;
  }

  /**
   * An insert starts in the selection of its segment. The peak is the number of threads that
   * inserted in the segment at the same time, independent of the core count and of collisions.
   */
  private void insertStarted() {
    assert isHeldByCurrentThread();
    if (++inFlight > peakInFlight) {
      peakInFlight = inFlight;
      if (parent != null) {
        parent.peakInFlightRaised(inFlight);
      }
    }
  }

  /** The insert ended, by its submit or without one */
  private void insertDone() {
    assert isHeldByCurrentThread();
    inFlight--;
    assert inFlight >= 0;
  }

  /**
   * The hash belongs to this segment. After a split a thread that routed before may come to
   * the old segment with a hash of the new one. Always true for an eviction that is not split.
   */
  private boolean owns(int hash) {
    assert isHeldByCurrentThread();
    return (hash & routeMask) == routeIndex;
  }

  /**
   * The router, to route again a call that came to the wrong segment, see {@link #owns(int)}.
   * Called after the lock is released: the router takes the lock of another segment.
   */
  private Eviction router() {
    assert router != null : "a hash of another segment only after a split";
    return router;
  }

  /**
   * The number of segments as this segment sees them, {@code 1 << depth}: a chunk lets one
   * thread evict for several inserts while it holds the lines, which pays off with the threads
   * that made the segments split. One segment evicts single entries. Not from the number of
   * CPUs, so the eviction does not depend on the machine. Below
   * {@value #MINIMUM_CAPACITY_FOR_CHUNKING} entries per segment, single entries, so a chunk is at
   * most 6% of its segment.
   */
  private int calculateChunkSize(long size) {
    if (noChunking || size < MINIMUM_CAPACITY_FOR_CHUNKING) { return 1; }
    return Math.min(MAXIMAL_CHUNK_SIZE, 1 << depth);
  }

  @Override
  public boolean isWeigherPresent() {
    return weigher != null;
  }

  /**
   * Call weigher with the value.
   * Exceptions have the minimum weight. A weight of 0 is legal.
   */
  private int calculateWeight(Entry e, Object v) {
    if (v instanceof ExceptionWrapper) { return 1; }
    int weight = weigher.weigh(e.getKey(), v);
    if (weight < 0) {
      throw new IllegalArgumentException("weight must be positive.");
    }
    return weight;
  }

  /**
   * Called upon eviction or deletion
   */
  protected void updateTotalWeightForRemove(Entry e) {
    assert isHeldByCurrentThread();
    if (!isWeigherPresent()) {
      return;
    }
    int entryWeight = getWeightFromEntry(e);
    totalWeight -= entryWeight;
    evictedWeight += entryWeight;
  }

  private int getWeightFromEntry(Entry e) {
    assert isHeldByCurrentThread();
    return decompressWeight(e.getCompressedWeight());
  }

  @Override
  public boolean updateWeight(Entry e) {
    if (!isWeigherPresent()) {
      return false;
    }
    lock();
    try {
      updateAccumulatedWeightInLock(e);
      sizeChanged();
      return isEvictionNeeded(0);
    } finally {
      unlock();
    }
  }

  /**
   * Update total weight in this eviction segment. The total weight differs from
   * the accumulated entry weight, since it is based on the stored decompressed, compressed
   * weight. We calculate based on the stored weight, because we don't want to call the
   * weigher for deletion again, which may cause wrong counts.
   */
  protected void updateAccumulatedWeightInLock(Entry e) {
    assert isHeldByCurrentThread();
    Object v = e.getValueOrException();
    int requestedCompressedWeight = compressWeight(calculateWeight(e, v));
    if (e.getCompressedWeight() != requestedCompressedWeight) {
      long decompressedEntryWeight = decompressWeight(e.getCompressedWeight());
      long requestedWeightWithLostPrecision = decompressWeight(requestedCompressedWeight);
      totalWeight += requestedWeightWithLostPrecision - decompressedEntryWeight;
      e.setCompressedWeight(requestedCompressedWeight);
    }
  }

  private static int decompressWeight(int weight) {
    return IntegerTo16BitFloatingPoint.expand(weight);
  }

  private static int compressWeight(int weight) {
    return IntegerTo16BitFloatingPoint.compress(weight);
  }

  /**
   * Remove and update statistics if not removed already.
   * An entry may be removed already if we race with {@link #removeAll}
   * which is triggered by {@link org.cache2k.api.Cache#clear}
   */
  private void removeEventually(Entry e, int reason) {
    if (!e.isRemovedFromReplacementList()) {
      removeFromReplacementList(e);
      updateTotalWeightForRemove(e);
      if (reason == REMOVED_EXPIRED) {
        expiredRemovedCnt++;
      } else if (reason == REMOVED_VIRGIN) {
        virginRemovedCnt++;
      } else {
        removedCnt++;
      }
      sizeChanged();
    }
  }

  /**
   * The size includes the entries being evicted, the running evictions are space for inserts,
   * except one entry per insert that holds a chunk, it is for this insert. Without
   * that, with chunk size 1, an insert relied on the eviction of another insert, the size went
   * above the limit and the next insert evicted again in its own lock acquisitions, for about
   * 40% of the inserts with two threads at capacity 100.
   */
  private boolean isEvictionNeeded(int spaceNeeded) {
    if (isWeigherPresent()) {
      return totalWeight + spaceNeeded > maxWeight;
    } else {
      return getSize() + spaceNeeded + insertsWithChunk - evictionRunningCount > maxSize;
    }
  }

  @Override
  public void evictEventuallyBeforeInsert() {
    evictEventually(1);
  }

  /**
   * Evicts one chunk and returns it to finish it together with the insert, see
   * {@link #submitWithoutTriggeringEviction(Entry, Object)}. Falls back to
   * {@link #evictEventuallyBeforeInsert()}, which finishes each chunk in its own lock
   * acquisition and repeats, if more than one chunk might be needed: with a weigher, if an
   * entry of the chunk was skipped because it is processing, or if the segment is still above
   * its limit with the chunk evicted. The latter happens after a capacity reduction: the
   * capacity change stops while inserts hold evicted chunks, which replace an entry each but
   * do not reduce the size. Without the repetition each insert would evict one chunk and
   * the size would stay above the limit.
   */
  @Override
  public Object evictEventuallyBeforeInsertOnSegment(int hashCodeHint) {
    if (weigher != null) {
      evictEventuallyBeforeInsert();
      return null;
    }
    Entry[] chunk;
    boolean moreNeeded;
    Object work;
    ColdStorage.@Nullable Drops<?> drops = null;
    int dropsClearCount = 0;
    if (!EvictionTuning.SKIP_WHEN_BUSY || noChunking) {
      lock();
    } else if (!tryLock()) {
      return SKIPPED;
    }
    try {
      boolean owned = owns(hashCodeHint);
      if (owned) {
        insertStarted();
        if (router != null && isSplitDue() && router.trySplit(this) && !owns(hashCodeHint)) {
          insertDone();
          owned = false;
        }
      }
      if (!owned) {
        work = MOVED;
        chunk = null;
        moreNeeded = false;
      } else {
        work = beforeEvictionInLock();
        drops = takeColdStorageDropsInLock();
        dropsClearCount = heapCache.getClearOrCloseCount();
        chunk = fillEvictionChunk(1);
        if (chunk != null) {
          insertsWithChunk++;
        }
        moreNeeded = chunk != null && isEvictionNeeded(0);
      }
    } finally {
      unlock();
    }
    if (work == MOVED) {
      return router().evictEventuallyBeforeInsertOnSegment(hashCodeHint);
    }
    dropStubs(drops, dropsClearCount);
    beforeEvictionUnlocked(work);
    if (chunk == null) { return this; }
    int processCount = removeFromHash(chunk);
    if (processCount == chunk.length && !moreNeeded) {
      return chunk;
    }
    boolean evictMore;
    lock();
    try {
      finishInsertEvictionInLock(chunk);
      evictMore = isEvictionNeeded(1);
    } finally {
      unlock();
    }
    if (evictMore) {
      evictEventuallyBeforeInsert();
    }
    return this;
  }

  @Override
  public void completeEviction(int hashCodeHint, Object pendingEviction) {
    if (pendingEviction == null || pendingEviction == SKIPPED) { return; }
    if (pendingEviction instanceof AbstractEviction) {
      ((AbstractEviction) pendingEviction).endInsertCountedHere();
      return;
    }
    lock();
    try {
      assert owns(hashCodeHint);
      endInsertInLock(pendingEviction);
    } finally {
      unlock();
    }
  }

  /**
   * End of an insert, with its chunk, the segment that counted it, or {@link #SKIPPED}.
   *
   * @return the segment that counted the insert, if it is another one: an insert without a
   *         chunk that crossed a split. The caller counts it down there, after its own unlock.
   */
  private @Nullable AbstractEviction endInsertInLock(@Nullable Object pendingEviction) {
    if (pendingEviction == null) {
      return null;
    }
    if (pendingEviction == SKIPPED) {
      skippedCount++;
      return null;
    }
    if (pendingEviction instanceof AbstractEviction) {
      if (pendingEviction == this) {
        insertDone();
        return null;
      }
      return (AbstractEviction) pendingEviction;
    }
    insertDone();
    finishInsertEvictionInLock((Entry[]) pendingEviction);
    return null;
  }

  /** The end of an insert that this segment counted, without a chunk */
  private void endInsertCountedHere() {
    lock();
    try {
      insertDone();
    } finally {
      unlock();
    }
  }

  /**
   * In the selection, with the lock held: the split is wanted and the segment is quiet, so
   * the selection splits it now, see {@link #splitInLock}. Wanted when the inserting threads
   * want more segments than this segment's share: fewer than the peak of the inserts in flight
   * times {@link EvictionTuning#SEGMENT_PERCENT}. One thread needs no second segment, threads
   * meet only from two on. A segment with a chunk outstanding splits at a later selection.
   */
  private boolean isSplitDue() {
    if (!splitWanted) {
      int peak = peakInFlight;
      if (peak < 2) {
        return false;
      }
      int segments = 1 << depth;
      if ((long) segments * 100 >= (long) peak * EvictionTuning.SEGMENT_PERCENT) {
        return false;
      }
      splitWanted = mayBeSplit();
    }
    return splitWanted && isQuiet();
  }

  /**
   * No thread holds evicted entries of the segment: chunks are selected and finished under the
   * lock, so a split under the lock moves no entry that is being evicted.
   */
  private boolean isQuiet() {
    return insertsWithChunk == 0 && evictionRunningCount == 0;
  }

  /** The bounds of a split: the number of segments and the limit, see {@link #MIN_LIMIT_TO_SPLIT} */
  private boolean mayBeSplit() {
    return (1 << depth) < MAX_SEGMENTS
      && (maxSize == Long.MAX_VALUE || maxSize >= MIN_LIMIT_TO_SPLIT);
  }

  /**
   * The eviction can split its segments: no weigher (the weight would split unevenly), no
   * strict eviction (one segment), and the implementation supports it, see {@link #canSplit()}.
   */
  public boolean isSplittable() {
    return weigher == null && !noChunking && canSplit();
  }

  /**
   * Hook, the implementation can move its entries to a new segment, see
   * {@link #splitEntriesInLock}. Not here.
   */
  protected boolean canSplit() {
    return false;
  }

  /**
   * Hook, moves the entries with the bit set in {@link Entry#intHash()} to the new segment,
   * with both locks held, keeping their order and state.
   */
  protected void splitEntriesInLock(AbstractEviction target, int bit) {
    throw new UnsupportedOperationException();
  }

  /**
   * For the segmented eviction: this segment has the hashes
   * {@code (hash & ((1 << depth) - 1)) == index}, and with {@code splits} it routes calls back
   * to it. Before the segment is published. A fixed number of segments does not split; the
   * depth still gives the chunk size.
   */
  public void initRoute(SegmentedEviction parent, boolean splits, int depth, int index) {
    this.parent = parent;
    this.router = splits ? parent : null;
    this.depth = depth;
    this.routeMask = (1 << depth) - 1;
    this.routeIndex = index;
  }

  /** For the router, with its structure lock held, which every split holds too */
  public int getDepth() {
    return depth;
  }

  /** For the router, with its structure lock held, which every split holds too */
  public int getRouteIndex() {
    return routeIndex;
  }

  /**
   * For testing: ask for a split, within the bounds, and split now if the segment is quiet,
   * otherwise at a later selection.
   */
  public void splitForTesting() {
    lock();
    try {
      if (router != null && mayBeSplit()) {
        splitWanted = true;
        if (isQuiet()) {
          router.trySplit(this);
        }
      }
    } finally {
      unlock();
    }
  }

  /**
   * For the router, with its structure lock and the lock of this segment held: split this
   * segment in two by the next bit of the hash. A thread that routed before the split and comes
   * here with a hash of the new segment is sent back to the router, see {@link #owns(int)}. The
   * new segment is published before this lock is released.
   *
   * @param factory a new segment with the given limit
   * @param total the capacity of all segments, the limit of a segment follows from its depth
   * @param publish puts the new segment into the routing
   */
  public void splitInLock(LongFunction<AbstractEviction> factory, long total,
                          Consumer<AbstractEviction> publish) {
    assert isHeldByCurrentThread();
    assert splitWanted && isQuiet();
    splitWanted = false;
    int bit = 1 << depth;
    long limit = EvictionFactory.determineMaxSize(total, bit << 1);
    AbstractEviction target = factory.apply(limit);
    target.initRoute(parent, true, depth + 1, routeIndex | bit);
    target.insertIdleStamp = insertIdleStamp;
    target.idleStamp = idleStamp;
    target.lock();
    try {
      target.peakInFlight = peakInFlight;
      depth++;
      routeMask = (bit << 1) - 1;
      splitEntriesInLock(target, bit);
      if (coldStorage != null) {
        target.coldStorage = coldStorage.split(hc -> (Entry.intHash(hc) & bit) != 0, limit);
      }
      maxSize = limit;
      if (estimatedEntryCapacity > 0) {
        updatesSizesAfterLimitReached();
        target.updatesSizesAfterLimitReached();
      }
      sizeChanged();
      target.sizeChanged();
    } finally {
      target.unlock();
    }
    publish.accept(target);
  }

  /** The entry belongs to this segment, for integrity checks with the lock held */
  protected boolean ownsEntry(Entry e) {
    return (e.intHash() & routeMask) == routeIndex;
  }

  /** Finish the chunk of an insert, which no longer holds it */
  private void finishInsertEvictionInLock(Entry[] chunk) {
    assert isHeldByCurrentThread();
    insertsWithChunk--;
    assert insertsWithChunk >= 0;
    finishEvictionInLock(chunk);
  }

  /**
   * Remove the evicted entries of the chunk from the replacement list, the entries are
   * removed from the hash table already.
   */
  private void finishEvictionInLock(Entry[] chunk) {
    assert isHeldByCurrentThread();
    removeChunkFromReplacementListOnEvict(chunk);
    evictionRunningCount -= chunk.length;
    evictChunkReuse = chunk;
    sizeChanged();
  }

  /**
   * Hook, called with the lock held after the size or the weight changed. Does nothing here.
   */
  protected void sizeChanged() { }

  /**
   * Hook, called with the lock held at the start of an eviction, before the entries to evict
   * are chosen: returns work to do before the eviction without a lock, see
   * {@link #beforeEvictionUnlocked(Object)}, {@code null} for none, as here.
   */
  protected @Nullable Object beforeEvictionInLock() {
    return null;
  }

  /**
   * Hook, called without a lock held, before the chosen entries are evicted, with the work
   * from {@link #beforeEvictionInLock()}. Does nothing here.
   */
  protected void beforeEvictionUnlocked(@Nullable Object work) { }

  /**
   * Hook, evicts the entry from the cache, with the entry lock held, only without eviction
   * listener. Here it is removed from the hash table, and from the replacement list when the
   * eviction finishes.
   *
   * @return true, if the entry left the replacement list already, see
   *         {@link #evictFromReplacementListInLock(Entry)}: the eviction forgets it, the entry
   *         may enter the list again before the eviction finishes
   */
  protected boolean evictEntryLocked(Entry e) {
    if (coldStorage != null) {
      return heapCache.evictToColdStorage(e, this);
    }
    heapCache.removeEntryForEviction(e);
    return false;
  }

  /**
   * Hook, called with the lock held after all entries were removed. Does nothing here.
   */
  protected void removedAllInLock() { }

  /**
   * Entries of the drop queue of the cold storage, taken in the locked section the eviction
   * enters anyway, at most a chunk per eviction, so the drops of many keys spread over many
   * evictions. Step 1 of the eviction with a cold storage, see {@code ColdStorageSupport}.
   */
  private ColdStorage.@Nullable Drops<?> takeColdStorageDropsInLock() {
    assert isHeldByCurrentThread();
    return coldStorage != null ? coldStorage.takeDrops(getChunkSizeInLock()) : null;
  }

  /**
   * Drop the stubs of the drop queue entries, which needs their entry locks, so this runs
   * without a lock held. The address of a dropped stub, if above 0, is released in the segment
   * that owns the key now; a key without a stub is skipped, see {@link ColdStorage}. Step 2 of
   * the eviction with a cold storage.
   */
  private void dropStubs(ColdStorage.@Nullable Drops<?> drops, int clearCount) {
    if (drops == null) {
      return;
    }
    int dropped = 0;
    for (int i = 0; i < drops.size(); i++) {
      @Nullable Object key = drops.getKeyObj(i);
      long hashCode = drops.getStoredHashCode(i);
      long address = heapCache.dropStubOf(key, hashCode);
      if (address == HeapCacheForEviction.NO_STUB) {
        continue;
      }
      dropped++;
      if (address > 0) {
        releaseFromColdStorage(key, hashCode, (int) address, clearCount);
      }
    }
    if (dropped > 0) {
      lock();
      try {
        if (heapCache.getClearOrCloseCount() == clearCount) {
          stubCount -= dropped;
        }
      } finally {
        unlock();
      }
    }
  }

  /**
   * The entry becomes a stub: it leaves the replacement list like an evicted entry, its content
   * goes into the cold storage of this segment and it is counted as stub, in one lock. Step 3 of
   * the eviction, called by the heap cache with the entry lock held, before the entry becomes a
   * stub. The entry stays in the replacement list until here: not in it any more, a clear
   * removed it, any other removal needs the entry lock. No routing check: a segment with evicted
   * entries outstanding does not split.
   *
   * @return the address of the content, see {@link ColdStorage#add}, or {@link #CLEARED}
   */
  public <K, V> long addToColdStorage(Entry<K, V> e) {
    lock();
    try {
      if (e.isRemovedFromReplacementList()) {
        return CLEARED;
      }
      evictFromReplacementListInLock(e);
      int address = this.<K, V>coldStorage().add(e, maxSize);
      stubCount++;
      return address;
    } finally {
      unlock();
    }
  }

  /**
   * The stub was in the hash table when the clear count was read, so with the count unchanged
   * under the lock it still is: a clear holds all eviction locks, and only a clear removes a
   * stub without its entry lock.
   */
  @Override
  public <K, V> long restoreFromColdStorage(Entry<K, V> stub, ColdStorage.Restore<K, V> restore,
                                            int clearCount) {
    boolean moved;
    lock();
    try {
      moved = !owns(stub.intHash());
      if (!moved) {
        if (heapCache.getClearOrCloseCount() != clearCount) {
          return ColdStorage.GONE;
        }
        stubCount--;
        return this.<K, V>coldStorage().take(stub, stub.getStubAddress(), restore);
      }
    } finally {
      unlock();
    }
    return router().restoreFromColdStorage(stub, restore, clearCount);
  }

  /** See {@link #restoreFromColdStorage(Entry, ColdStorage.Restore, int)} for the clear count */
  @Override
  public <K, V> boolean releaseStub(Entry<K, V> stub, int clearCount) {
    boolean moved;
    lock();
    try {
      moved = !owns(stub.intHash());
      if (!moved) {
        if (heapCache.getClearOrCloseCount() != clearCount) {
          return false;
        }
        this.<K, V>coldStorage().release(stub.getKeyObj(), stub.hashCode, stub.getStubAddress());
        stub.stubToVirgin();
        stubCount--;
        return true;
      }
    } finally {
      unlock();
    }
    return router().releaseStub(stub, clearCount);
  }

  @Override
  public long getStubCount() {
    return stubCount;
  }

  /**
   * The clear count is read with the eviction lock: a clear increments it and clears the
   * storages with all locks held, so either both happened or none.
   */
  @Override
  public void releaseFromColdStorage(@Nullable Object key, long hashCode, int address,
                                     int clearCount) {
    boolean moved;
    lock();
    try {
      moved = !owns(Entry.intHash(hashCode));
      if (!moved && heapCache.getClearOrCloseCount() == clearCount) {
        coldStorage().release(key, hashCode, address);
      }
    } finally {
      unlock();
    }
    if (moved) {
      router().releaseFromColdStorage(key, hashCode, address, clearCount);
    }
  }

  @Override
  public void dropColdStorage() {
    if (coldStorage == null) {
      return;
    }
    lock();
    try {
      coldStorage.dropAll();
    } finally {
      unlock();
    }
  }

  /**
   * Hook, appended to {@link #toString()}, with the lock held. Empty here.
   */
  protected String toStringExtension() {
    return "";
  }

  /**
   * Total weight of the entries, with the lock held.
   */
  protected final long getTotalWeightInLock() {
    assert isHeldByCurrentThread();
    return totalWeight;
  }

  /**
   * Number of entries evicted in one go, with the lock held.
   */
  protected final int getChunkSizeInLock() {
    assert isHeldByCurrentThread();
    return chunkSize;
  }

  @Override
  public void evictEventually() {
    evictEventually(0);
  }

  /**
   * Perform eviction, if needed.
   *
   * <p>We might do a second eviction attempt, if not within limits.
   * An eviction might be skipped after the entry is elected for eviction
   * from the eviction algorithm, if its currently processing.
   *
   * <p>If a weigher is present we might need to evict more than one entry.
   */
  private void evictEventually(int spaceNeeded) {
    Entry[] chunk;
    Object work;
    ColdStorage.@Nullable Drops<?> drops;
    int dropsClearCount;
    lock();
    try {
      work = beforeEvictionInLock();
      drops = takeColdStorageDropsInLock();
      dropsClearCount = heapCache.getClearOrCloseCount();
      chunk = fillEvictionChunk(spaceNeeded);
    } finally {
      unlock();
    }
    dropStubs(drops, dropsClearCount);
    beforeEvictionUnlocked(work);
    if (chunk == null) { return; }
    boolean needsEviction = (evictChunk(chunk, spaceNeeded) & 1) > 0;
    if (!needsEviction) { return; }
    long loop = 1;
    if (weigher != null) {
      lock();
      try {
        loop = getSize();
      } finally {
        unlock();
      }
    }
    while (needsEviction && loop-- > 0) {
      lock();
      try {
        chunk = fillEvictionChunk(spaceNeeded);
      } finally {
        unlock();
      }
      needsEviction = (evictChunk(chunk, spaceNeeded) & 1) > 0;
    }
  }

  private Entry[] fillEvictionChunk(int spaceNeeded) {
    assert isHeldByCurrentThread();
    if (!isEvictionNeeded(spaceNeeded)) {
      return null;
    }
    if (evictionRunningCount == 0 && estimatedEntryCapacity < getSize()) {
      updatesSizesAfterLimitReached();
    }
    Entry[] chunk = evictChunkReuse;
    evictChunkReuse = null;
    if (chunk == null) {
      chunk = new Entry[chunkSize];
    }
    evictionRunningCount += chunk.length;
    for (int i = 0; i < chunk.length; i++) {
      chunk[i] = findEvictionCandidate();
      assert !chunk[i].isRemovedFromReplacementList();
    }
    return chunk;
  }

  private int evictChunk(Entry[] chunk, int spaceNeeded) {
    assert !isHeldByCurrentThread();
    if (chunk == null) { return 0; }
    int processCount = removeFromHash(chunk);
    return (processCount << 1) | finishEviction(chunk, spaceNeeded);
  }

  /**
   * @return 1 if more eviction is needed
   */
  private int finishEviction(Entry[] chunk, int spaceNeeded) {
    lock();
    try {
      finishEvictionInLock(chunk);
      return isEvictionNeeded(spaceNeeded) ? 1 : 0;
    } finally {
      unlock();
    }
  }

   @Override
   public void updateIdleScanClock(int stamp) {
     assert stamp >= 0 && stamp <= IdleStampClock.MASK;
     lock();
     try {
       insertIdleStamp = stamp;
     } finally {
       unlock();
     }
   }

   @Override
   public long evictIdleEntries(int maxScan, int stamp) {
     assert stamp >= 0 && stamp <= IdleStampClock.MASK;
     Entry[] chunk;
     long maxScanCount = 0;
     long evictedCount = 0;
     do {
       lock();
       try {
         idleStamp = stamp;
         long scanCount = getScanCount();
         if (scanCount >= maxScanCount) {
           if (maxScanCount > 0) {
             break;
           }
           maxScanCount = scanCount + maxScan;
         }
         chunk = fillEvictChunkWithIdlers(maxScan);
       } finally {
         unlock();
       }
       evictedCount += evictChunk(chunk, 0) >> 1;
     } while (chunk != null);
     return evictedCount;
   }

  private Entry[] fillEvictChunkWithIdlers(int maxScan) {
    assert maxScan > 0;
    assert isHeldByCurrentThread();
    Entry[] chunk = evictChunkReuse;
    evictChunkReuse = null;
    if (chunk == null) { chunk = new Entry[chunkSize]; }
    int i = 0;
    long stopScanCount = getScanCount() + maxScan;
    while (i < chunk.length && getScanCount() < stopScanCount) {
      chunk[i] = findIdleCandidate((int) (stopScanCount - getScanCount()));
      assert chunk[i] == null || !chunk[i].isRemovedFromReplacementList();
      if (chunk[i] == null) { break; }
      i++;
    }
    if (i > 0) {
      evictionRunningCount += chunk.length;
      return chunk;
    }
    evictChunkReuse = chunk;
    return null;
  }

  /**
   * Eviction was run successfully. Update internal sizes.
   * This works regardless whether a max entry count is configured
   * or a weigher is used.
   */
  private void updatesSizesAfterLimitReached() {
    estimatedEntryCapacity = getSize();
    updateHotMax();
    resetChunkSize();
  }

   private void resetChunkSize() {
     int targetChunkSize = calculateChunkSize(getSize());
     if (targetChunkSize != chunkSize) {
       chunkSize = targetChunkSize;
       evictChunkReuse = null;
     }
   }

   private int removeFromHash(Entry[] chunk) {
    if (noListenerCall) {
      return removeFromHashWithoutListener(chunk);
    }
    return removeFromHashWithListener(chunk);
  }

  /**
   * If there is concurrent processing going on, we skip that entry.
   * An entry may have been also already evicted in another task.
   */
  private int removeFromHashWithoutListener(Entry[] chunk) {
    int processCount = 0;
    for (int i = 0; i < chunk.length; i++) {
      Entry e = chunk[i];
      if (e == null) { continue; }
      synchronized (e) {
        if (e.isEvicted() || e.isProcessing()) {
          chunk[i] = null;
          continue;
        }
        if (evictEntryLocked(e)) {
          chunk[i] = null;
        }
      }
      processCount++;
    }
    return processCount;
  }

  /**
   * Same as {@link #removeFromHash(Entry[])}
   * Before calling the listener, we need to lock the entry, to keep other
   * operations or evictions in concurrent tasks away from it.
   */
  private int removeFromHashWithListener(Entry[] chunk) {
    int processCount = 0;
    for (int i = 0; i < chunk.length; i++) {
      Entry e = chunk[i];
      Entry.ProcessingOwner owner;
      synchronized (e) {
        if (e.isEvicted() || e.isProcessing()) {
          chunk[i] = null; continue;
        }
        owner = e.startProcessing(Entry.PROCESSING_EVICT);
      }
      listener.onEvictionFromHeap(e);
      synchronized (e) {
        e.processingDone(owner);
        heapCache.removeEntryForEviction(e);
      }
      processCount++;
    }
    return processCount;
  }

  private void removeChunkFromReplacementListOnEvict(Entry[] chunk) {
    for (int i = 0; i < chunk.length; i++) {
      Entry e = chunk[i];
      if (e != null) {
        evictFromReplacementListInLock(e);
        /* we reuse the chunk array, null the array position to avoid memory leak */
        chunk[i] = null;
      }
    }
  }

  /**
   * Remove an evicted entry from the replacement list and count it, if not done already. With
   * the lock held. Called for the entries of a chunk when the eviction finishes; an extension
   * may call it earlier, in {@link #evictEntryLocked(Entry)}, so the entry is out of the list
   * before its lock is released, and return true there.
   */
  protected final void evictFromReplacementListInLock(Entry e) {
    assert isHeldByCurrentThread();
    if (!e.isRemovedFromReplacementList()) {
      removeFromReplacementListOnEvict(e);
      updateTotalWeightForRemove(e);
      evictedCount++;
    }
  }

  @Override
  public EvictionMetrics getMetrics() {
    lock();
    try {
      return getMetricsLocked();
    } finally {
      unlock();
    }
  }

  @Override
  public int getPeakInFlightWithoutLock() {
    return peakInFlight;
  }

  @Override
  public EvictionMetrics getMetricsLocked() {
    assert isHeldByCurrentThread();
    long size = getSize();
    long newEntryCounter = this.newEntryCounter;
    long removedCnt = this.removedCnt;
    long virginRemovedCnt = this.virginRemovedCnt;
    long expiredRemovedCnt = this.expiredRemovedCnt;
    long evictedCount = this.evictedCount;
    long maxSize = this.maxSize;
    long maxWeight = this.maxWeight;
    long totalWeight = this.totalWeight;
    long evictedWeight = this.evictedWeight;
    int evictionRunningCount = this.evictionRunningCount;
    long scanCount = getScanCount();
    int inFlight = this.inFlight;
    int peakInFlight = this.peakInFlight;
    long skippedCount = this.skippedCount;
    return new EvictionMetrics() {
      @Override public long getSize() { return size; }
      @Override public long getNewEntryCount() { return newEntryCounter; }
      @Override public long getRemovedCount() { return removedCnt; }
      @Override public long getVirginRemovedCount() { return virginRemovedCnt; }
      @Override public long getExpiredRemovedCount() { return expiredRemovedCnt; }
      @Override public long getEvictedCount() { return evictedCount; }
      @Override public long getMaxSize() { return maxSize; }
      @Override public long getMaxWeight() { return maxWeight; }
      @Override public long getTotalWeight() { return totalWeight; }
      @Override public long getEvictedWeight() { return evictedWeight; }
      @Override public int getEvictionRunningCount() { return evictionRunningCount; }
      @Override public long getScanCount() { return scanCount; }
      @Override public int getInFlight() { return inFlight; }
      @Override public int getPeakInFlight() { return peakInFlight; }
      @Override public long getSkippedCount() { return skippedCount; }
    };
  }

  @Override
  public void close(InternalCacheCloseContext closeContext) { }

   @Override
  public <T> T runLocked(Supplier<T> j) {
    lock();
    try {
      return j.get();
    } finally {
      unlock();
    }
  }

  public String toString() {
    lock();
    try {
      return toStringLocked();
    } finally {
      unlock();
    }
  }

  @Override
  public String toStringLocked() {
    assert isHeldByCurrentThread();
    String s = "impl=" + this.getClass().getSimpleName() +
      ", chunkSize=" + chunkSize;
    if (isWeigherPresent()) {
      s +=
        ", maxWeight=" + maxWeight +
          ", totalWeight=" + totalWeight;
    } else {
      s +=
        ", maxSize=" + maxSize;
    }
    s +=
      ", size=" + getSize() +
      ", inFlight=" + inFlight +
      ", peakInFlight=" + peakInFlight +
      ", skipped=" + skippedCount +
      ", peakAboveLimit=" + peakAboveLimit +
      ", depth=" + depth;
    if (coldStorage != null) {
      s += ", coldStorage(" + coldStorage.describe() + ")";
    }
    return s + toStringExtension();
  }

  /**
   * Update the limits and run eviction loop with chunks to get rid
   * of entries fast. Gives up the lock to send events and allow
   * other cache operations while adaption happens.
   */
  @Override
  public void changeCapacity(long entryCountOrWeight) {
    if (entryCountOrWeight < 0) {
      throw new IllegalArgumentException("Negative capacity or weight");
    }
    if (entryCountOrWeight <= 0) {
      throw new IllegalArgumentException("Capacity or weight of 0 is not supported");
    }
    Entry[] chunk;
    lock();
    try {
      modifyCapacityLimits(entryCountOrWeight);
      sizeChanged();
      chunk = fillEvictionChunk(0);
    } finally {
      unlock();
    }
    while (chunk != null) {
      evictChunk(chunk, 0);
      lock();
      try {
        chunk = fillEvictionChunk(0);
        if (chunk == null) {
          updatesSizesAfterLimitReached();
        }
      } finally {
        unlock();
      }
    }
  }

  private void modifyCapacityLimits(long entryCountOrWeight) {
    if (isWeigherPresent()) {
      maxWeight = entryCountOrWeight;
    } else {
      maxSize = entryCountOrWeight;
    }
  }

  @Override
  public final long removeAll() {
    assert isHeldByCurrentThread();
    long removedCount = removeAllFromReplacementList();
    if (coldStorage != null) {
      coldStorage.clear();
    }
    stubCount = 0;
    removedAllInLock();
    totalWeight = 0;
    assert getSize() == 0;
    sizeChanged();
    return removedCount;
  }

  protected abstract long getSize();

  /**
   * Remove entries from the replacement list without locking the entry itself.
   */
  protected abstract long removeAllFromReplacementList();

  /**
   * Place the entry as a new entry into the eviction data structures.
   */
  protected abstract void insertIntoReplacementList(Entry e);

  /**
   * Find a candidate for eviction. The method may return the identical
   * if called many times but not sufficient more candidates are available.
   * In any situation, subsequent calls must iterate all entries.
   */
  protected abstract Entry findEvictionCandidate();

  /**
   * The last idle scan of the entry is at least one idle scan time ago.
   */
  protected final boolean isIdleDue(Entry e) {
    return IdleStampClock.isDue(idleStamp, e.getIdleStamp());
  }

  /**
   * Find an entry without access since the last idle scan.
   *
   * @return the entry, or {@code null} if none was found within {@code maxScan} scans
   */
  protected abstract @Nullable Entry findIdleCandidate(int maxScan);

  /**
   * Identical to {@link #removeFromReplacementList(Entry)} by default but
   * allows the eviction algorithm to do additional bookkeeping of eviction history.
   */
  protected abstract void removeFromReplacementListOnEvict(Entry e);

  /**
   * Remove entry from the eviction data structures, because it was evicted or deleted.
   */
  protected abstract void removeFromReplacementList(Entry e);

  /**
   * Gets called when eviction is needed. Used by the eviction algorithm to update
   * the clock sizes.
   */
  protected abstract void updateHotMax();

  protected abstract long getScanCount();

}
