// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.jspecify.annotations.Nullable;
import org.cache2k.config.Cache2kConfig;
import org.cache2k.core.Entry;
import org.cache2k.core.ExceptionWrapper;
import org.cache2k.core.IntegerTo16BitFloatingPoint;
import org.cache2k.core.api.InternalCacheCloseContext;
import org.cache2k.operation.Weigher;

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
 * @author Jens Wilke
 */
@SuppressWarnings({"WeakerAccess", "SynchronizationOnLocalVariableOrMethodParameter", "unchecked",
  "rawtypes"})
public abstract class AbstractEviction implements Eviction {

  public static final int MINIMAL_CHUNK_SIZE = 4;
  public static final int MAXIMAL_CHUNK_SIZE = 64;
  public static final long MINIMUM_CAPACITY_FOR_CHUNKING = 1000;

  private final Weigher weigher;
  protected final HeapCacheForEviction heapCache;
  protected final Object lock = new Object();
  private final InternalEvictionListener listener;
  private final boolean noListenerCall;
  private final boolean noChunking;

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

  private int evictionRunningCount = 0;
  private long newEntryCounter;
  private long removedCnt;
  private long expiredRemovedCnt;
  private long virginRemovedCnt;
  private long evictedCount;
  private long totalWeight;
  private long evictedWeight;
   /**
    * Incremented at start of new idle scan round to account for removals.
    * Only a few bits used, max value is {@link Entry#SCAN_ROUND_MASK}.
    */
   protected int idleScanRound;
   /**
    * @see EvictionMetrics#getIdleNonEvictDrainCount()
    */
   protected long idleNonEvictDrainCount;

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
    * Start a new idle scan round. At the moment this resets the drain count and
    * increments the scan round counter.
    * <p>Future: init chunk size for more efficient eviction, update/adapt hot max
    */
   @Override
   public long startNewIdleScanRound() {
    synchronized (lock) {
      idleNonEvictDrainCount = 0;
      idleScanRound = (idleScanRound + 1) & Entry.SCAN_ROUND_MASK;
      return getScanCount();
    }
   }

   @Override
  public boolean submitWithoutTriggeringEviction(Entry e, Object pendingEviction) {
    synchronized (lock) {
      if (pendingEviction != null) {
        finishEvictionInLock((Entry[]) pendingEviction);
      }
      assert e.isNotYetInsertedInReplacementList();
      insertIntoReplacementList(e);
      assert !e.isRemovedFromReplacementList();
      newEntryCounter++;
      return isEvictionNeeded(1);
    }
  }

  @Override
  public void removeWithoutTriggeringEviction(Entry e, int reason) {
    synchronized (lock) {
      removeEventually(e, reason);
    }
  }

  private static int calculateChunkSize(boolean noChunking, long maxSize) {
    if (noChunking || maxSize < MINIMUM_CAPACITY_FOR_CHUNKING) { return 1; }
    return Math.min(
      MAXIMAL_CHUNK_SIZE,
      MINIMAL_CHUNK_SIZE + Runtime.getRuntime().availableProcessors() - 1);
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
    assert Thread.holdsLock(lock);
    if (!isWeigherPresent()) {
      return;
    }
    int entryWeight = getWeightFromEntry(e);
    totalWeight -= entryWeight;
    evictedWeight += entryWeight;
  }

  private int getWeightFromEntry(Entry e) {
    assert Thread.holdsLock(lock);
    return decompressWeight(e.getCompressedWeight());
  }

  @Override
  public boolean updateWeight(Entry e) {
    if (!isWeigherPresent()) {
      return false;
    }
    synchronized (lock) {
      updateAccumulatedWeightInLock(e);
      return isEvictionNeeded(0);
    }
  }

  /**
   * Update total weight in this eviction segment. The total weight differs from
   * the accumulated entry weight, since it is based on the stored decompressed, compressed
   * weight. We calculate based on the stored weight, because we don't want to call the
   * weigher for deletion again, which may cause wrong counts.
   */
  protected void updateAccumulatedWeightInLock(Entry e) {
    assert Thread.holdsLock(lock);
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
   * which is triggered by {@link org.cache2k.Cache#clear}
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
      if (e.getScanRound() != idleScanRound) {
        idleNonEvictDrainCount++;
      }
    }
  }

  private boolean isEvictionNeeded(int spaceNeeded) {
    if (isWeigherPresent()) {
      return totalWeight + spaceNeeded > maxWeight;
    } else {
      return getSize() + spaceNeeded - evictionRunningCount > maxSize;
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
    synchronized (lock) {
      chunk = fillEvictionChunk(1);
      moreNeeded = chunk != null && isEvictionNeeded(1);
    }
    if (chunk == null) { return null; }
    int processCount = removeFromHash(chunk);
    if (processCount == chunk.length && !moreNeeded) {
      return chunk;
    }
    if ((finishEviction(chunk, 1) & 1) > 0) {
      evictEventuallyBeforeInsert();
    }
    return null;
  }

  @Override
  public void completeEviction(int hashCodeHint, Object pendingEviction) {
    if (pendingEviction == null) { return; }
    synchronized (lock) {
      finishEvictionInLock((Entry[]) pendingEviction);
    }
  }

  /**
   * Remove the evicted entries of the chunk from the replacement list, the entries are
   * removed from the hash table already.
   */
  private void finishEvictionInLock(Entry[] chunk) {
    assert Thread.holdsLock(lock);
    removeChunkFromReplacementListOnEvict(chunk);
    evictionRunningCount -= chunk.length;
    evictChunkReuse = chunk;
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
    synchronized (lock) {
      chunk = fillEvictionChunk(spaceNeeded);
    }
    if (chunk == null) { return; }
    boolean needsEviction = (evictChunk(chunk, spaceNeeded) & 1) > 0;
    if (!needsEviction) { return; }
    long loop = 1;
    if (weigher != null) {
      synchronized (lock) {
        loop = getSize();
      }
    }
    while (needsEviction && loop-- > 0) {
      synchronized (lock) {
        chunk = fillEvictionChunk(spaceNeeded);
      }
      needsEviction = (evictChunk(chunk, spaceNeeded) & 1) > 0;
    }
  }

  private Entry[] fillEvictionChunk(int spaceNeeded) {
    assert Thread.holdsLock(lock);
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
    assert !Thread.holdsLock(lock);
    if (chunk == null) { return 0; }
    int processCount = removeFromHash(chunk);
    return (processCount << 1) | finishEviction(chunk, spaceNeeded);
  }

  /**
   * @return 1 if more eviction is needed
   */
  private int finishEviction(Entry[] chunk, int spaceNeeded) {
    synchronized (lock) {
      finishEvictionInLock(chunk);
      return isEvictionNeeded(spaceNeeded) ? 1 : 0;
    }
  }

   public long evictIdleEntries(int maxScan) {
     Entry[] chunk;
     long maxScanCount = 0;
     long evictedCount = 0;
     do {
       synchronized (lock) {
         long scanCount = getScanCount();
         if (scanCount >= maxScanCount) {
           if (maxScanCount > 0) {
             break;
           }
           maxScanCount = scanCount + maxScan;
         }
         chunk = fillEvictChunkWithIdlers(maxScan);
       }
       evictedCount += evictChunk(chunk, 0) >> 1;
     } while (chunk != null);
     return evictedCount;
   }

  private Entry[] fillEvictChunkWithIdlers(int maxScan) {
    assert maxScan > 0;
    assert Thread.holdsLock(lock);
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
     int targetChunkSize = calculateChunkSize(noChunking, getSize());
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
        if (e.isGone() || e.isProcessing()) {
          chunk[i] = null;
          continue;
        }
        heapCache.removeEntryForEviction(e);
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
        if (e.isGone() || e.isProcessing()) {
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
        if (!e.isRemovedFromReplacementList()) {
          removeFromReplacementListOnEvict(e);
          updateTotalWeightForRemove(e);
          evictedCount++;
        }
        /* we reuse the chunk array, null the array position to avoid memory leak */
        chunk[i] = null;
      }
    }
  }

  @Override
  public EvictionMetrics getMetrics() {
    synchronized (lock) {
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
      long idleNonEvictDrainCount = this.idleNonEvictDrainCount;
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
        @Override public long getIdleNonEvictDrainCount() { return idleNonEvictDrainCount; }
      };
    }
  }

  @Override
  public void close(InternalCacheCloseContext closeContext) { }

   @Override
  public <T> T runLocked(Supplier<T> j) {
    synchronized (lock) {
      return j.get();
    }
  }

  public String toString() {
    synchronized (lock) {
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
        ", size=" + getSize();
      return s;
    }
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
    synchronized (lock) {
      modifyCapacityLimits(entryCountOrWeight);
      chunk = fillEvictionChunk(0);
    }
    while (chunk != null) {
      evictChunk(chunk, 0);
      synchronized (lock) {
        chunk = fillEvictionChunk(0);
        if (chunk == null) {
          updatesSizesAfterLimitReached();
        }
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
    assert Thread.holdsLock(lock);
    long removedCount = removeAllFromReplacementList();
    totalWeight = 0;
    assert getSize() == 0;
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
