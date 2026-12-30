// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheEntry;
import org.jspecify.annotations.Nullable;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.core.timing.Tasks;
import org.cache2k.core.timing.TimerTask;
import org.cache2k.api.expiry.ExpiryPolicy;
import org.cache2k.core.operation.ExaminationEntry;
import org.cache2k.core.eviction.EntryData;
import org.cache2k.core.eviction.IdleStampClock;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.api.io.LoadExceptionInfo;

/**
 * The cache entry. This is a combined hash table entry with hashCode and
 * and collision list (other field) and it contains a double linked list
 * (next and previous) for the eviction algorithm.
 *
 * <p>When an entry is present and its value is updated, the entry objects
 * stays the same. The entry object is used for locking and coordination of
 * all concurrent accesses to it.
 *
 * <p>The entry is only used as {@link CacheEntry} directly and handed to the
 * application when it is locked and the values are stable, that is for example
 * when the loader is called.
 *
 * @author Jens Wilke
 */
@SuppressWarnings("unchecked")
public abstract class Entry<K, V>
  implements CacheEntry<K, V>, ExaminationEntry<K, V>, EntryData<K, V> {

  /**
   * A value greater as this means it is a time value.
   */
  public static final int EXPIRY_TIME_MIN = 32;

  {
    assert EXPIRY_TIME_MIN <= TimeReference.MINIMUM_TICKS;
  }

  /**
   * bigger or equal means entry has / contains valid data
   */
  public static final int DATA_VALID = 16;

  /** @see #isVirgin() */
  public static final int VIRGIN = 0;

  /** @see #isExpiredState() */
  public static final int EXPIRED = 4;

  /** Expired, but protect entry from removal, since refresh is started. */
  public static final int EXPIRED_REFRESH_PENDING = 5;

  /**
   * Content of {@link #misc} after the entry was evicted, see {@link #isEvicted()}: removed from
   * the hash table, see {@link #isGone()}, or a stub, see {@link #isStub()}.
   */
  private static final Object EVICTED = new Object() {
    @Override
    public String toString() { return "EVICTED"; }
  };

  /**
   * Value of a stub, see {@link #isStub()}. For a reader without lock an expired entry without
   * data, unique by identity.
   */
  private static final Object STUB = new ExpiredWrapper(null, false);

  /**
   * Holds the associated entry value or an exception via the {@link ExceptionWrapper}, and the
   * state of the entry: {@code null} if virgin, the value wrapped in an
   * {@link ExpiryWrapper} with sharp expiry, or in an {@link ExpiredWrapper} if expired.
   * Without a wrapper the value is valid until the timer expires it. The state wrappers are
   * never visible outside, see {@link #getValueOrWrapper()}. A {@code null} value is never
   * valid: it is rejected or, with immediate expiry, kept in an {@link ExpiredWrapper}.
   */
  private volatile Object valueOrWrapper;

  /**
   * Either the spreaded hash code or the key in case keys are integers or longs, see
   * {@link IntKeyEntry} and {@link LongKeyEntry}. The hash table and the eviction derive
   * an int hash from it.
   *
   * @see HeapCache#spreadHash(int)
   * @see #intHash()
   */
  public final long hashCode;

  /**
   * Hash implementation: Link to another entry in the same hash table slot when the hash
   * code collides.
   */
  public Entry<K, V> another;

  /**
   * Hit counter. Modified directly by heap cache and eviction algorithm. Until the cache is
   * full only sampled hits are recorded, each adds the sampling interval, see
   * {@link HeapCache#recordHit(Entry)}.
   *
   * <p>Incremented without a lock, see {@link HeapCache#recordHit(Entry)}: concurrent
   * increments get lost. Word tearing: on a 32 bit VM a write of this non-volatile long may
   * happen in two halves (JLS 17.7), and a read may combine halves of different writes. All
   * writes, the increment and the eviction setting or decreasing it, stay below 2^32 in
   * practice, so the high half is always 0 and a torn read yields a value that was written
   * before: the same as a lost increment. Only beyond 2^32 hits on one entry without an
   * eviction scan, a torn value can be off by 2^32, e.g. read as 0. Tolerated, the counter is
   * a heuristic; volatile would cost a barrier per hit. See OPEN.md for an int counter.
   */
  public long hitCnt;

  /**
   * Usually this contains the reference to the timer task. In some cases, like when exceptions
   * happen we will link to the PiggyBack object to add more information as needed. While
   * processing, the owner of the processing is the head of the chain.
   *
   * <p>Guarded by the entry lock, also for the owner of the processing: a blind write may
   * change the entry while a load runs and take over or end its processing, see
   * {@link #takeOverLoad}.
   */
  private Object misc;

  /** Lru list: pointer to next element or list head */
  public Entry next;

  /** Lru list: pointer to previous element or list head */
  public Entry prev;

  /** Marker for Clock-PRO clock */
  private int hotAndWeight;

  /**
   * @param hashCode the stored hash code or key, see {@link #hashCode}
   */
  protected Entry(long hashCode) {
    this.hashCode = hashCode;
  }

  /**
   * Replace the value and keep the state, e.g. when an {@link AccessWrapper} is removed.
   * Setting a value together with a new state is done by
   * {@link #setValueAndRawExpiry(Object, long)}.
   */
  public void setValueOrWrapper(Object valueOrWrapper) {
    assert Thread.holdsLock(this);
    assert !(valueOrWrapper instanceof StateWrapper);
    Object current = this.valueOrWrapper;
    assert current != null : "state of a virgin entry is set with the value";
    if (current instanceof StateWrapper) {
      this.valueOrWrapper = ((StateWrapper) current).withValue(valueOrWrapper);
    } else {
      this.valueOrWrapper = valueOrWrapper;
    }
  }

  @Override
  public LoadExceptionInfo<K, V> getExceptionInfo() {
    Object v = getValueOrExceptionNoAccess();
    if (v instanceof ExceptionWrapper) {
      return ((ExceptionWrapper<K, V>) v);
    }
    return null;
  }

  /**
   * The value or exception wrapper, without counting an access for refresh ahead.
   */
  public Object getValueOrExceptionNoAccess() {
    Object v = getValueOrWrapper();
    if (v instanceof AccessWrapper) {
      return ((AccessWrapper<?>) v).getValueNoTouch();
    }
    return v;
  }

  /**
   * Checks for an exception, which does not count as an access for refresh ahead.
   */
  public boolean hasException() {
    return getValueOrExceptionNoAccess() instanceof ExceptionWrapper;
  }

  public boolean equalsValue(V v) {
    Object ve = getValueOrException();
    if (ve == null) { return v == ve; }
    return ve.equals(v);
  }

  /**
   * Should never be called under normal circumstances. For efficiency reasons the entry is
   * handed to the expiry policy directly, only in case it is not an exception wrapper.
   */
  public V getValue() {
    return HeapCache.returnValue(getValueOrWrapper());
  }

  /**
   * The value of the entry or an {@link ExceptionWrapper}.
   */
  public Object getValueOrException() {
    return toValueOrException(getValueOrWrapper());
  }

  /**
   * The value or an {@link ExceptionWrapper}, an {@link AccessWrapper} counts the access.
   */
  public static Object toValueOrException(Object valueOrWrapper) {
    if (valueOrWrapper instanceof AccessWrapper) {
      return ((AccessWrapper<?>) valueOrWrapper).getValueOrException();
    }
    return valueOrWrapper;
  }

  /**
   * The value, an {@link AccessWrapper} or an {@link ExceptionWrapper}. A state wrapper
   * is removed.
   */
  public Object getValueOrWrapper() {
    Object v = valueOrWrapper;
    if (v instanceof StateWrapper) {
      return ((StateWrapper) v).valueOrWrapper;
    }
    return v;
  }

  /**
   * State of the entry around its value. Never visible outside the entry. Immutable, since it
   * is read without the entry lock.
   */
  abstract static class StateWrapper extends ValueWrapper<Object> {
    final Object valueOrWrapper;

    StateWrapper(Object valueOrWrapper) {
      assert !(valueOrWrapper instanceof StateWrapper);
      this.valueOrWrapper = valueOrWrapper;
    }

    /** Same state, other value */
    abstract StateWrapper withValue(Object valueOrWrapper);

    @Override
    public Object getValue() {
      return HeapCache.returnValue(valueOrWrapper);
    }
  }

  /**
   * Value with sharp expiry: the entry is fresh until the expiry time is reached.
   */
  static final class ExpiryWrapper extends StateWrapper {
    final long expiryTime;

    ExpiryWrapper(Object valueOrWrapper, long expiryTime) {
      super(valueOrWrapper);
      assert expiryTime > 0;
      this.expiryTime = expiryTime;
    }

    @Override
    StateWrapper withValue(Object valueOrWrapper) {
      return new ExpiryWrapper(valueOrWrapper, expiryTime);
    }
  }

  /**
   * The entry is expired, the value is kept, e.g. with {@code keepDataAfterExpired} or for a
   * refresh. Allocated only when an expired entry stays in the cache.
   */
  static final class ExpiredWrapper extends StateWrapper {
    /** Expired, but protect entry from removal, since refresh is started. */
    final boolean refreshPending;

    ExpiredWrapper(Object valueOrWrapper, boolean refreshPending) {
      super(valueOrWrapper);
      this.refreshPending = refreshPending;
    }

    @Override
    StateWrapper withValue(Object valueOrWrapper) {
      return new ExpiredWrapper(valueOrWrapper, refreshPending);
    }
  }

  /**
   * The key object, or the boxed key of an {@link IntKeyEntry} or {@link LongKeyEntry}.
   * These keep the key in {@link #hashCode}, which does not tell whether it was an int
   * or a long key, so the entry class knows the key type. Callers often have only the
   * entry and not the cache, so the entry needs to know the key type itself.
   */
  @Override
  public abstract K getKey();

  /**
   * An int hash of the stored hash code or key, for data structures that only need an
   * int, like the eviction segments and the ghost table. A value in the int range, e.g. a
   * spread hash code or an int key, is returned unchanged, otherwise the high bits are mixed in.
   */
  public int intHash() {
    return intHash(hashCode);
  }

  /**
   * {@link #intHash()} of a stored hash code or key, see {@link #hashCode}.
   */
  public static int intHash(long hashCode) {
    int low = (int) hashCode;
    return low ^ (int) ((hashCode - low) >>> 32);
  }

  /**
   * Get the raw object reference. Is {@code null} for the {@link IntHeapCache} and
   * the {@link LongHeapCache}.
   */
  public abstract K getKeyObj();

  /**
   * Provide cache entry for inspection by policies, e.g. the expiry policy.
   * Accesss to the value should not count towards an access for the refresh policy.
   */
  public CacheEntry<K, V> getInspectionEntry() {
    Object obj = getValueOrExceptionNoAccess();
    if (obj instanceof ExceptionWrapper) { return null; }
    return new CacheEntry<K, V>() {
      @Override
      public K getKey() {
        return Entry.this.getKey();
      }
      @Override
      public V getValue() {
        return (V) obj;
      }
      @Override
      public @Nullable LoadExceptionInfo<K, V> getExceptionInfo() {
        return null;
      }
    };
  }

  /**
   * Time the entry was last updated by put or by fetching it from the cache loader.
   * Only recorded if requested by {@code recordModificationTime}, kept in a piggy back,
   * so entries without it need no space.
   */
  public void setModificationTime(long t) {
    assert Thread.holdsLock(this);
    ModificationTimePiggyBack pb = getPiggyBack(ModificationTimePiggyBack.class);
    if (pb != null) {
      pb.time = t;
      return;
    }
    insertPiggyBack(new ModificationTimePiggyBack(t));
  }

  /**
   * Modification time or 0 if not recorded. Takes the entry lock, since it is also read
   * without it, by the examine phase of the entry processor. Only used with
   * {@code recordModificationTime}.
   */
  @Override
  public long getModificationTime() {
    synchronized (this) {
      ModificationTimePiggyBack pb = getPiggyBack(ModificationTimePiggyBack.class);
      return pb != null ? pb.time : 0;
    }
  }

  /**
   * The owner of the processing, at the head of the piggy back chain in {@link #misc} while
   * the entry is processing.
   */
  private ProcessingOwner getOwner() {
    Object obj = misc;
    return obj instanceof ProcessingOwner ? (ProcessingOwner) obj : null;
  }

  /** Kinds of processing without an entry action, for {@link #startProcessing(String)} */
  public static final String PROCESSING_LOAD = "load";
  public static final String PROCESSING_COMPUTE = "compute";
  public static final String PROCESSING_EVICT = "evict";

  /**
   * Starts long operation on entry without an entry action, a marker is inserted as owner.
   *
   * @param kind what processes the entry, for diagnostics
   * @see #startProcessing(ProcessingOwner)
   */
  public ProcessingOwner startProcessing(String kind) {
    return startProcessing(new ProcessingMarker(kind));
  }

  /**
   * Starts long operation on entry. Pins the entry in the cache.
   *
   * @return the owner of the processing, to end it with {@link #processingDone(ProcessingOwner)}
   */
  public ProcessingOwner startProcessing(ProcessingOwner owner) {
    assert Thread.holdsLock(this);
    assert !isProcessing();
    assert !isEvicted() : "no processing of a removed entry or a stub";
    assert owner.next == null : "owner is used once";
    owner.next = existingPiggyBackForInserting();
    misc = owner;
    assert isProcessing();
    return owner;
  }

  /**
   * True if the owner is processing this entry.
   */
  public boolean isProcessingBy(ProcessingOwner owner) {
    return misc == owner;
  }

  /**
   * Remove the owner from the piggy back chain and notify all that wait for processing
   * this entry. A remaining timer task is stored directly again. Only the owner ends its
   * processing. If the owner removed the entry, the removal ended the processing already,
   * see {@link #setGone()}.
   */
  public void processingDone(ProcessingOwner owner) {
    assert Thread.holdsLock(this);
    assert owner != null && (misc == owner || misc == EVICTED) :
      "processing is ended by its owner";
    if (misc == owner) {
      endProcessing(owner);
    }
  }

  /**
   * The owner leaves, the piggy backs it kept are stored again, the threads that wait for the
   * processing are notified.
   */
  private void endProcessing(ProcessingOwner owner) {
    notifyAll();
    PiggyBack next = owner.next;
    owner.next = null;
    if (next instanceof TaskPiggyBack && next.next == null) {
      misc = ((TaskPiggyBack) next).task;
    } else {
      misc = next;
    }
    assert !isProcessing();
  }

  /**
   * Expiry state as long: {@link #VIRGIN}, {@link #EXPIRED},
   * {@link #EXPIRED_REFRESH_PENDING}, the expiry time, negative for sharp expiry, or
   * {@link ExpiryPolicy#ETERNAL}. Without sharp expiry the time comes from the timer task.
   */
  public long getRawExpiry() {
    Object v = valueOrWrapper;
    if (v == null) {
      return VIRGIN;
    }
    if (v instanceof ExpiredWrapper) {
      return ((ExpiredWrapper) v).refreshPending ? EXPIRED_REFRESH_PENDING : EXPIRED;
    }
    if (v instanceof ExpiryWrapper) {
      return -((ExpiryWrapper) v).expiryTime;
    }
    return getTimerExpiryTime();
  }

  /**
   * Expiry time of the timer task or {@link ExpiryPolicy#ETERNAL} if no timer is running.
   * The timer task is read with the entry lock, which is cheap if already held.
   */
  private long getTimerExpiryTime() {
    TimerTask task;
    synchronized (this) {
      task = getTask();
    }
    return task != null ? ((Tasks<?, ?>) task).getExpiryTime() : ExpiryPolicy.ETERNAL;
  }

  /**
   * Expiry time / refresh time, always positive.
   */
  @Override
  public long getExpiryTime() {
    return isDataAvailable() ? Math.abs(getRawExpiry()) : ExpiryTimeValues.NEUTRAL;
  }

  /**
   * Set the expiry state and keep the value.
   *
   * @see #setValueAndRawExpiry(Object, long)
   */
  public void setRawExpiry(long v) {
    setValueAndRawExpiry(getValueOrWrapper(), v);
  }

  /**
   * Set the value and the expiry state with one write, so a reader without the lock sees
   * the value only with its state. The timer task is set before.
   *
   * @param v the expiry state as returned by
   *          {@link org.cache2k.core.timing.Timing#stopStartTimer(Entry, long, long)}.
   *          A negative value means sharp expiry: the value is wrapped in an
   *          {@link ExpiryWrapper} with the time, which is checked by {@link #hasFreshData}.
   */
  public void setValueAndRawExpiry(Object valueOrWrapper, long v) {
    assert Thread.holdsLock(this);
    assert !(valueOrWrapper instanceof StateWrapper);
    assert valueOrWrapper != null || v == EXPIRED || v == EXPIRED_REFRESH_PENDING
      : "null value only when expired, otherwise the entry would be virgin";
    if (v < 0) {
      this.valueOrWrapper = new ExpiryWrapper(valueOrWrapper, -v);
    } else if (v == EXPIRED) {
      this.valueOrWrapper = new ExpiredWrapper(valueOrWrapper, false);
    } else if (v == EXPIRED_REFRESH_PENDING) {
      this.valueOrWrapper = new ExpiredWrapper(valueOrWrapper, true);
    } else {
      assert v >= DATA_VALID : "unexpected expiry state " + v;
      assert !isGone() : "no valid state for a removed entry";
      assert v == DATA_VALID || v == getTimerExpiryTime() : "time in timer task";
      this.valueOrWrapper = valueOrWrapper;
    }
  }

  /**
   * Make sure entry processing is properly finished, otherwise threads waiting for
   * an entry get stuck.
   *
   * <p>Usually no exceptions happens, but the CacheClosedException is happening out of order
   * and stops processing to properly finish.
   */
  public void ensureAbort(ProcessingOwner owner, boolean finished) {
    if (finished) {
      return;
    }
    synchronized (this) {
      if (isProcessingBy(owner)) {
        processingDone(owner);
      }
    }
  }

  /**
   * True if an operation is processing the entry. Decisions on it are made with the entry
   * lock held.
   */
  public boolean isProcessing() {
    return misc instanceof ProcessingOwner;
  }

  /**
   * For a blind write: wait for a concurrent processing, unless it is a load. A load is
   * neutralised instead: its processing ends here, the write proceeds at once and changes the
   * entry in place with the entry lock held. The load does not store its result: it finds
   * itself no longer the owner, see {@link #isProcessingBy(ProcessingOwner)}, an entry action
   * is told as well, see {@link ProcessingOwner#neutralize()}.
   */
  public void waitForProcessingOrNeutralizeLoad() {
    assert Thread.holdsLock(this);
    boolean interrupt = false;
    while (isProcessing()) {
      ProcessingOwner owner = getOwner();
      if (owner.isNeutralizableLoad()) {
        owner.neutralize();
        endProcessing(owner);
        break;
      }
      try {
        wait();
      } catch (InterruptedException ignore) {
        interrupt = true;
      }
    }
    if (interrupt) {
      Thread.currentThread().interrupt();
    }
  }

  /**
   * For a blind write that needs the processing ownership itself, an entry action:
   * if the entry is processing by a load, neutralise the load and take over the
   * processing. The piggy back chain moves to the new owner, the load ends without
   * touching the entry.
   *
   * @return true if the new owner processes the entry now
   */
  public boolean takeOverLoad(ProcessingOwner newOwner) {
    assert Thread.holdsLock(this);
    assert newOwner.next == null : "owner is used once";
    ProcessingOwner owner = getOwner();
    if (owner == null || !owner.isNeutralizableLoad()) {
      return false;
    }
    owner.neutralize();
    newOwner.next = owner.next;
    owner.next = null;
    misc = newOwner;
    assert isProcessingBy(newOwner);
    return true;
  }

  public void waitForProcessing() {
    assert Thread.holdsLock(this);
    if (!isProcessing()) {
      return;
    }
    boolean interrupt = false;
    do {
      try {
        wait();
      } catch (InterruptedException ignore) {
        interrupt = true;
      }
    } while (isProcessing());
    if (interrupt) {
      Thread.currentThread().interrupt();
    }
  }

  /**
   * Holds the marker for {@link #next} of an entry removed from the replacement list. In a
   * class of its own: a static field of {@code Entry} with a subclass instance would deadlock
   * the class initialization, when one thread initializes {@code Entry} and another a subclass,
   * which needs {@code Entry} initialized first.
   */
  private static final class ListRemoved {
    static final Entry MARKER = new ObjKeyEntry();
  }

  /** Reset next as a marker for {@link #isRemovedFromReplacementList()} */
  public void removedFromList() {
    next = ListRemoved.MARKER;
    prev = null;
  }

  /** Check that this entry is removed from the list, may be used in assertions. */
  public boolean isRemovedFromReplacementList() {
    return next == ListRemoved.MARKER;
  }

  /**
   * Entry was not inserted into the replacement list AND not removed from replacement list.
   * In practise it may happen that an entry gets removed before even entering the replacement list,
   * because of clear.
   */
  public boolean isNotYetInsertedInReplacementList() {
    return next == null;
  }

  public Entry shortCircuit() {
    return next = prev = this;
  }

  /**
   * Initial state of an entry.
   */
  public boolean isVirgin() {
    return valueOrWrapper == null;
  }

  /**
   * The entry value was fetched and is valid, which means it can be
   * returned by the cache. If a valid entry gets removed from the
   * cache the data is still valid. This is because a concurrent get needs to
   * return the data. There is also the chance that an entry is removed by eviction,
   * or is never inserted to the cache, before the get returns it.
   *
   * <p>Even if this is true, the data may be expired. Use hasFreshData() to
   * make sure to get not expired data.
   */
  public boolean isDataAvailable() {
    Object v = valueOrWrapper;
    return v != null && !(v instanceof ExpiredWrapper);
  }

  public boolean isDataAvailableOrProbation() {
    return isDataAvailable();
  }

  /**
   * Use this entry as currentEntry in expiry policy, loader and resilience policy
   */
  public boolean isValidOrExpiredAndNoException() {
    return (isDataAvailable() || isExpiredState()) && !hasException();
  }

  /**
   * Entry has a valid value and is fresh / not expired. This predicate may depend on
   * the clock, if the expiry of an entry was not yet detected by the cache, e.g.
   * the internal expiry event is not yet delivered.
   *
   * <p>Logic duplicates in {@link EntryAction#hasFreshData()}
   *
   * @see EntryAction#hasFreshData()
   */
  public boolean hasFreshData(TimeReference t) {
    Object v = valueOrWrapper;
    return (v instanceof ValueWrapper ? freshValueOrWrapper(v, t) : v) != null;
  }

  /**
   * Content of the entry for the fast path of a read without the lock. {@code null} means
   * virgin. A plain value, which is not a {@link ValueWrapper}, is fresh and returned as is.
   * Everything else is a {@link ValueWrapper}: the state wrappers, {@link AccessWrapper} and
   * {@link ExceptionWrapper}, which go through {@link #freshValueOrWrapper}. So a hit needs
   * one type check, the null check is part of {@code instanceof}:
   *
   * <pre>{@code
   * Object v = e.getRawValueOrWrapper();
   * if (v != null && !(v instanceof ValueWrapper)) {
   *   return (V) v;
   * }
   * v = Entry.freshValueOrWrapper(v, clock);
   * if (v != null) ...
   * }</pre>
   *
   * <p>State and value come from one read, so the value returned is the one checked.
   */
  public Object getRawValueOrWrapper() {
    return valueOrWrapper;
  }

  /**
   * Slow path of a read, see {@link #getRawValueOrWrapper()}: the value, an
   * {@link AccessWrapper} or an {@link ExceptionWrapper} if fresh, otherwise {@code null}:
   * virgin, expired, or sharp expiry time reached.
   */
  public static @Nullable Object freshValueOrWrapper(@Nullable Object v, TimeReference t) {
    if (v instanceof StateWrapper) {
      if (v instanceof ExpiryWrapper && t.ticks() < ((ExpiryWrapper) v).expiryTime) {
        return ((ExpiryWrapper) v).valueOrWrapper;
      }
      return null;
    }
    return v;
  }

  /**
   * Fresh data until: 0 if no fresh data, {@link Long#MAX_VALUE} if fresh without time
   * check, or the sharp expiry time.
   *
   * @see #hasFreshData(TimeReference)
   */
  public long getFreshUntil() {
    Object v = valueOrWrapper;
    if (v instanceof StateWrapper) {
      return v instanceof ExpiryWrapper ? ((ExpiryWrapper) v).expiryTime : 0;
    }
    return v != null ? Long.MAX_VALUE : 0;
  }

  /**
   * The entry expired, still in the cache and subject to removal from the cache
   * if {@link HeapCache#isKeepAfterExpired()} is false. {@code true} means that
   * the expiry was detected by the cache. To find out whether the entry is valid
   * and not expired {@link #hasFreshData(TimeReference)} needs to be used.
   */
  public boolean isExpiredState() {
    Object v = valueOrWrapper;
    return v instanceof ExpiredWrapper && !((ExpiredWrapper) v).refreshPending;
  }

  /**
   * Expired, a refresh is started and protects the entry from removal.
   */
  public boolean isExpiredRefreshPending() {
    Object v = valueOrWrapper;
    return v instanceof ExpiredWrapper && ((ExpiredWrapper) v).refreshPending;
  }

  /**
   * Mark the entry as removed from the hash table. The piggy backs are dropped, so the timer
   * task must be cancelled before. Only the owner removes a processing entry, as its last step
   * with the entry lock held: the removal ends the processing, the owner's
   * {@link #processingDone(ProcessingOwner)} finds it ended. Another operation waits for the
   * processing, the eviction skips a processing entry, a blind write ends a load first, see
   * {@link #waitForProcessingOrNeutralizeLoad()}. A removed entry keeps its value, a thread
   * that read the entry before may still return its data. A stub that is removed has no data,
   * its value becomes {@code null}, so it is gone and no stub.
   */
  public void setGone() {
    assert Thread.holdsLock(this);
    assert !isGone() : "removed once";
    if (isProcessing()) {
      notifyAll();
    }
    if (valueOrWrapper == STUB) {
      valueOrWrapper = null;
    }
    misc = EVICTED;
  }

  /**
   * The entry was evicted: removed from the hash table or a stub. An operation that locked it
   * looks it up again, the lookup restores a stub. The main test of the locked paths. With the
   * entry lock held.
   */
  public boolean isEvicted() {
    assert Thread.holdsLock(this);
    return misc == EVICTED;
  }

  /**
   * The entry is not present in the heap any more and was evicted, expired or removed.
   * Read with the entry lock held. A thread that looked up the entry before it was removed
   * may still return its data without the lock.
   */
  public boolean isGone() {
    assert Thread.holdsLock(this);
    return misc == EVICTED && valueOrWrapper != STUB;
  }

  /**
   * The entry is a stub: it stays in the hash table while its data is kept elsewhere, e.g. in
   * a history, see {@code HeapCache.restoreIfStub}. One read of the volatile value, exact
   * without lock: an entry becomes a stub and stops being one with the entry lock and the
   * lock of its hash table segment held, a reader that finds no fresh data checks it and
   * restores, which takes the lock. A stub is evicted, see {@link #isEvicted()}, and never
   * processing: an operation that locks one looks it up again. Core has no stubs.
   */
  public boolean isStub() {
    return valueOrWrapper == STUB;
  }

  /**
   * The entry becomes a stub, see {@link #isStub()}. Its content is kept in a cold storage, the
   * timer is cancelled before, other content of {@link #misc} is dropped. Replacing the value is
   * safe since the entry stays in the table: a reader that read the value before returns it,
   * linearised before the eviction, a reader after it sees no fresh data and restores. The
   * address of the content goes into {@link #hotAndWeight}: the stub is not in the replacement
   * list, hot flag, idle stamp and weight are free, see {@link #getStubAddress()}. With the
   * entry lock held, the eviction counted it as stub.
   *
   * @param address of the content in the cold storage
   */
  public final void toStub(int address) {
    assert Thread.holdsLock(this);
    assert !isProcessing() && !isEvicted();
    assert getTask() == null : "timer cancelled";
    misc = EVICTED;
    valueOrWrapper = STUB;
    hotAndWeight = address;
  }

  /** The address of the content of the stub in the cold storage, see {@link #toStub(int)} */
  public final int getStubAddress() {
    assert Thread.holdsLock(this);
    assert isStub();
    return hotAndWeight;
  }

  /**
   * The stub has data again, see {@link #toStub(int)}, the content as it was evicted, the
   * wrapper of a sharp expiry included, the caller starts the timer. The list links, the hot
   * flag, the idle stamp and the hit counter are reset, so it enters the replacement list like a
   * new entry; the weight comes back. With the entry lock and the eviction lock held.
   *
   * @param rawValueOrWrapper the restored content, see {@link #getRawValueOrWrapper()}
   * @param compressedWeight the weight as it was evicted, see {@link #getCompressedWeight()}
   */
  public final void stubToLive(Object rawValueOrWrapper, int compressedWeight) {
    assert Thread.holdsLock(this);
    assert isStub() && isEvicted();
    assert rawValueOrWrapper != STUB;
    assert compressedWeight >= 0 && compressedWeight <= 0xffff;
    next = null;
    prev = null;
    hotAndWeight = compressedWeight;
    hitCnt = 0;
    misc = null;
    valueOrWrapper = rawValueOrWrapper;
  }

  /**
   * The stub becomes a live entry without data, like a new entry, see {@link #isVirgin()}: a
   * write that does not read the old content, whose address was given back to the cold storage.
   * A reader without lock sees no data, the key is absent until the write. With the entry lock
   * and the eviction lock held.
   */
  public final void stubToVirgin() {
    assert Thread.holdsLock(this);
    assert isStub() && isEvicted();
    next = null;
    prev = null;
    hotAndWeight = 0;
    hitCnt = 0;
    misc = null;
    valueOrWrapper = null;
  }

  @Override
  public final long getStoredHashCode() {
    return hashCode;
  }

  /** Hot flag, idle stamp and weight; the address of the content while a stub */
  @Override
  public final int getHotAndWeight() {
    return hotAndWeight;
  }

  public boolean isHot() { return hotAndWeight < 0; }

  public void setHot(boolean f) {
    if (f) {
      hotAndWeight = hotAndWeight | 0x80000000;
    } else {
      hotAndWeight = hotAndWeight & 0x7fffffff;
    }
  }

  /**
   * Store weight as 16 bit floating point number.
   */
  public void setCompressedWeight(int v) {
    assert v >= 0 && v <= 0xffff;
    hotAndWeight = hotAndWeight & 0xffff0000 | v;
  }

  public int getCompressedWeight() {
    return hotAndWeight & 0x0000ffff;
  }

  private static final int IDLE_STAMP_POS = 16;
  private static final int IDLE_STAMP_MASK = IdleStampClock.MASK;
  private static final int IDLE_STAMPED = 1 << (IDLE_STAMP_POS + IdleStampClock.BITS);

  /**
   * Time of the last idle scan or the insert of this entry.
   *
   * @see IdleStampClock
   */
  public void setIdleStamp(int v) {
    assert v >= 0 && v <= IDLE_STAMP_MASK;
    hotAndWeight = hotAndWeight & ~(IDLE_STAMP_MASK << IDLE_STAMP_POS) | v << IDLE_STAMP_POS |
      IDLE_STAMPED;
  }

  /**
   * The entry needs a new idle stamp before the idle scan may evict it: it is new, or the
   * eviction reset its hit counter.
   */
  public void clearIdleStamp() {
    hotAndWeight = hotAndWeight & ~IDLE_STAMPED;
  }

  public boolean hasIdleStamp() {
    return (hotAndWeight & IDLE_STAMPED) != 0;
  }

  public int getIdleStamp() {
    return hotAndWeight >> IDLE_STAMP_POS & IDLE_STAMP_MASK;
  }

  public String toString(HeapCache c) {
    StringBuilder sb = new StringBuilder();
    sb.append("Entry{");
    sb.append("id=").append(System.identityHashCode(this));
    Object obj = misc;
    if (obj instanceof ProcessingOwner) {
      sb.append(", processing=").append(((ProcessingOwner) obj).describeProcessing());
    }
    sb.append(", key=");
    Object key = getKeyObj();
    if (key == null) {
      sb.append(hashCode);
    } else {
      sb.append(key);
      if (c != null && (HeapCache.spreadHash(key.hashCode()) != hashCode)) {
        sb.append(", keyMutation=true");
      }
    }
    Object valueOrException = getValueOrExceptionNoAccess();
    if (valueOrException instanceof ExceptionWrapper) {
      sb.append(", exception=")
        .append((((ExceptionWrapper) valueOrException).getException().getClass().getSimpleName()));
    } else if (valueOrException != null) {
      sb.append(", valueId=").append(System.identityHashCode(valueOrException));
    } else {
      sb.append(", value=null");
    }
    long t = Thread.holdsLock(this) ? getModificationTime() : 0;
    if (t > 0) {
      sb.append(", modificationTime=").append(formatTicks(t));
    }
    long nrt = getRawExpiry();
    if (nrt < 0) {
      sb.append(", nextRefreshTime(sharp)=").append(formatTicks(-nrt));
    } else if (nrt == ExpiryPolicy.ETERNAL) {
      sb.append(", nextRefreshTime=ETERNAL");
    } else if (nrt >= EXPIRY_TIME_MIN) {
      sb.append(", nextRefreshTime(timer)=").append(formatTicks(nrt));
    } else {
      sb.append(", state=").append(nrt);
    }
    if (Thread.holdsLock(this)) {
      if (isGone()) {
        sb.append(", gone");
      } else if (isStub()) {
        sb.append(", stub");
      }
      if (getTask() != null) {
        sb.append(", timerState=").append(getTask());
      } else {
        sb.append(", noTimer");
      }
    } else {
      sb.append(", timerState=?");
    }
    sb.append("}");
    return sb.toString();
  }

  /**
   * Pass on the absolute time value. We cannot format to a readable value
   * since we don't know the time reference
   */
  private long formatTicks(long l) {
    return l;
  }

  @Override
  public String toString() {
    return toString(null);
  }

  public TimerTask getTask() {
    assert Thread.holdsLock(this);
    if (misc instanceof TimerTask) {
      return (TimerTask) misc;
    }
    TaskPiggyBack pb = getPiggyBack(TaskPiggyBack.class);
    if (pb != null) {
      return pb.task;
    }
    return null;
  }

  public <X> X getPiggyBack(Class<X> type) {
    assert Thread.holdsLock(this);
    Object obj = misc;
    if (!(obj instanceof PiggyBack)) {
      return null;
    }
    PiggyBack pb = (PiggyBack) obj;
    do {
      if (pb.getClass() == type) {
        return (X) pb;
      }
      pb = pb.next;
    } while (pb != null);
    return null;
  }

  public void setTask(TimerTask v) {
    assert Thread.holdsLock(this);
    if (misc == EVICTED) {
      assert v == null : "no timer for a removed entry or a stub";
      return;
    }
    if (misc == null || misc instanceof TimerTask) {
      misc = v;
      return;
    }
    TaskPiggyBack pb = getPiggyBack(TaskPiggyBack.class);
    if (pb != null) {
      pb.task = v;
      return;
    }
    insertPiggyBack(new TaskPiggyBack(v, null));
  }

  /**
   * The entry action processing the entry, or {@code null}.
   */
  public EntryAction getEntryAction() {
    Object obj = misc;
    return obj instanceof EntryAction ? (EntryAction) obj : null;
  }

  /**
   * Convert a timer task stored directly to a piggy back, so it can be linked.
   */
  private PiggyBack existingPiggyBackForInserting() {
    Object misc = this.misc;
    if (misc instanceof TimerTask) {
      return new TaskPiggyBack((TimerTask) misc, null);
    }
    return (PiggyBack) misc;
  }

  /**
   * Insert a piggy back into the chain. The owner of the processing stays at the head.
   */
  private void insertPiggyBack(PiggyBack pb) {
    assert Thread.holdsLock(this);
    assert misc != EVICTED : "no piggy back for a removed entry or a stub";
    assert pb.next == null;
    Object obj = misc;
    if (obj instanceof ProcessingOwner) {
      ProcessingOwner owner = (ProcessingOwner) obj;
      pb.next = owner.next;
      owner.next = pb;
      return;
    }
    pb.next = existingPiggyBackForInserting();
    misc = pb;
  }

  public void setSuppressedLoadExceptionInformation(LoadExceptionInfo w) {
    assert Thread.holdsLock(this);
    LoadExceptionPiggyBack inf = getPiggyBack(LoadExceptionPiggyBack.class);
    if (inf != null) {
      inf.info = w;
      return;
    }
    insertPiggyBack(new LoadExceptionPiggyBack(w, null));
  }

  /**
   * If the entry carries information about a suppressed exception, clear it.
   */
  public void resetSuppressedLoadExceptionInformation() {
    assert Thread.holdsLock(this);
    LoadExceptionPiggyBack inf = getPiggyBack(LoadExceptionPiggyBack.class);
    if (inf != null) {
      inf.info = null;
    }
  }

  public LoadExceptionInfo getSuppressedLoadExceptionInformation() {
    LoadExceptionPiggyBack inf = getPiggyBack(LoadExceptionPiggyBack.class);
    return inf != null ? inf.info : null;
  }

  public void setRefreshAheadPolicyData(Object v) {
    assert Thread.holdsLock(this);
    RefreshAheadPiggyBack inf = getPiggyBack(RefreshAheadPiggyBack.class);
    if (inf != null) {
      inf.policyData = v;
      return;
    }
    insertPiggyBack(new RefreshAheadPiggyBack(v, null));
  }

  public Object getRefreshAheadPolicyData() {
    RefreshAheadPiggyBack inf = getPiggyBack(RefreshAheadPiggyBack.class);
    return inf != null ? inf.policyData : null;
  }

  static class PiggyBack {
    PiggyBack next;

    PiggyBack(PiggyBack next) {
      this.next = next;
    }
  }

  /**
   * Owner of the processing of an entry, an {@link EntryAction} or a marker for processing
   * without an entry action, e.g. a load in {@link HeapCache} or eviction.
   */
  public abstract static class ProcessingOwner extends PiggyBack {

    ProcessingOwner() {
      super(null);
    }

    /**
     * A blind write (put or remove) replaced the data while this owner was loading, see
     * {@link #waitForProcessingOrNeutralizeLoad()} and {@link #takeOverLoad}: the owner is
     * not the owner of the processing any more and does not store the loaded value. For an
     * owner that needs to know it in another place than its result, an entry action. Called
     * with the entry lock held.
     */
    void neutralize() { }

    /** What processes the entry, for diagnostics in {@link Entry#toString(HeapCache)} */
    abstract String describeProcessing();

    /**
     * True if the owner waits for the loader and has not stored a result yet, so a blind
     * write may neutralise it. Called with the entry lock held. The owner switches from
     * loading to storing with the entry lock held, so a load is either neutralised before
     * it stores or the write waits.
     */
    abstract boolean isNeutralizableLoad();
  }

  /**
   * Owner of a processing without an entry action.
   */
  static final class ProcessingMarker extends ProcessingOwner {
    private final String kind;

    ProcessingMarker(String kind) {
      this.kind = kind;
    }

    @Override
    String describeProcessing() {
      return kind;
    }

    /**
     * A marker load stores its result within one locked section after the loader, see
     * {@link HeapCache#load(Entry, ProcessingOwner)}, so it is neutralisable as long as it is the
     * owner.
     */
    @Override
    boolean isNeutralizableLoad() {
      return kind == PROCESSING_LOAD;
    }
  }

  static class ModificationTimePiggyBack extends PiggyBack {
    long time;

    ModificationTimePiggyBack(long time) {
      super(null);
      this.time = time;
    }
  }

  static class TaskPiggyBack extends PiggyBack {
    TimerTask task;

    TaskPiggyBack(TimerTask task, PiggyBack next) {
      super(next);
      this.task = task;
    }
  }

  static class LoadExceptionPiggyBack extends PiggyBack {
    LoadExceptionInfo info;

    LoadExceptionPiggyBack(LoadExceptionInfo info, PiggyBack next) {
      super(next);
      this.info = info;
    }
  }

  static class RefreshAheadPiggyBack extends PiggyBack {
    Object policyData;

    RefreshAheadPiggyBack(Object policyData, PiggyBack next) {
      super(next);
      this.policyData = policyData;
    }
  }

  /*
   * **************************************** LRU list operation ********************************
   */

  public static <E extends Entry> E insertIntoTailCyclicList(E head, E e) {
    if (head == null) {
      return (E) e.shortCircuit();
    }
    e.next = head;
    e.prev = head.prev;
    head.prev = e;
    e.prev.next = e;
    return head;
  }

  public static <E extends Entry> E removeFromCyclicList(E head, E e) {
    assert (!(e == e.prev) || (e == e.next));
    assert (!(e == e.next) || (e == e.prev));
    assert (!(e.prev == e) || (e == head));
    if (e.next == e) {
      e.removedFromList();
      return null;
    }
    Entry eNext = e.next;
    e.prev.next = eNext;
    e.next.prev = e.prev;
    e.removedFromList();
    return e == head ? (E) eNext : head;
  }

  public static Entry removeFromCyclicList(Entry e) {
    assert (!(e == e.prev) || (e == e.next));
    assert (!(e == e.next) || (e == e.prev));
    Entry eNext = e.next;
    e.prev.next = eNext;
    e.next.prev = e.prev;
    e.removedFromList();
    return eNext == e ? null : eNext;
  }

  public static int getCyclicListEntryCount(Entry e) {
    if (e == null) { return 0; }
    Entry head = e;
    int cnt = 0;
    do {
      cnt++;
      e = e.next;
      if (e == null) {
        return -cnt;
      }
    } while (e != head);
    return cnt;
  }

  public static boolean checkCyclicListIntegrity(Entry e) {
    if (e == null) { return true; }
    Entry head = e;
    do {
      if (e.next == null) {
        return false;
      }
      if (e.next.prev != e) {
        return false;
      }
      e = e.next;
    } while (e != head);
    return true;
  }

}
