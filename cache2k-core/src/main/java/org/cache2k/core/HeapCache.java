// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheClosedException;
import org.cache2k.api.CacheEntry;
import org.cache2k.api.CacheManager;
import org.jspecify.annotations.Nullable;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.CacheType;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.core.internal.CommonMetrics;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheInfo;
import org.cache2k.core.eviction.AbstractEviction;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.eviction.EvictionMetrics;
import org.cache2k.core.eviction.HeapCacheForEviction;
import org.cache2k.core.operation.ExaminationEntry;
import org.cache2k.core.operation.Semantic;
import org.cache2k.core.operation.Operations;
import org.cache2k.core.concurrency.ThreadFactoryProvider;

import org.cache2k.core.timing.TimeAgnosticTiming;
import org.cache2k.core.timing.Timing;
import org.cache2k.core.util.Util;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.api.io.CacheLoader;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.core.log.Log;
import org.cache2k.api.event.CacheClosedListener;
import org.cache2k.api.io.AdvancedCacheLoader;
import org.cache2k.api.io.ExceptionPropagator;
import org.cache2k.api.io.LoadExceptionInfo;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.cache2k.core.util.Util.*;

/**
 * Foundation for all cache variants. All common functionality is in here.
 * For a (in-memory) cache we need three things: a fast hash table implementation, an
 * LRU list (a simple double linked list), and a fast timer.
 * The variants implement different eviction strategies.
 *
 * <p>Locking: The cache has a single structure lock obtained via {@link #lock} and also
 * locks on each entry for operations on it. Though, mutation operations that happen on a
 * single entry get serialized.
 *
 * @author Jens Wilke
 */
@SuppressWarnings({"rawtypes", "SynchronizationOnLocalVariableOrMethodParameter"})
public class HeapCache<K, V> extends BaseCache<K, V> implements HeapCacheForEviction<K, V> {

  protected final String name;
  public final CacheManagerImpl manager;
  protected final AdvancedCacheLoader<K, V> loader;
  protected TimeReference clock;
  @SuppressWarnings("unchecked")
  protected Timing<K, V> timing = TimeAgnosticTiming.ETERNAL;

  /** Used for tests */
  public Timing<K, V> getTiming() {
    return timing;
  }

  public TimeReference getTimeReference() {
    return clock;
  }

  /**
   * Structure lock of the cache. Every operation that needs a consistent structure
   * of the cache or modifies it needs to synchronize on this. Since this is a global
   * lock, locking on it should be avoided and any operation under the lock should be
   * quick.
   */
  public final Object lock = new Object();

  /** Statistics */

  protected final CommonMetrics.Updater metrics;

  /**
   * Counts the number of key mutations. The count is not guarded and racy, but does not need
   * to be exact. We don't put it to the metrics, because we do not want to have this disabled.
   */
  protected volatile long keyMutationCnt = 0;

  protected long clearedTime = 0;
  protected long startedTime = 0;

  Eviction eviction;

  /**
   * The stubs of a cold storage, {@code null} without, see {@link ColdStorageSupport}. Set at
   * initialization from the eviction, which keeps the storages.
   */
  private @Nullable ColdStorageSupport<K, V> coldStorage;

  /** Number of entries removed by clear. Guarded by: lock */
  protected long clearRemovedCnt = 0;

  /** Number of clear operations. Guarded by: lock */
  protected long clearCnt = 0;

  /**
   * Number of internal exceptions. Guarded by: lock.
   *
   *  @see InternalCacheInfo#getInternalExceptionCount()
   */
  protected long internalExceptionCnt = 0;

  private final Executor executor;

  private volatile Executor loaderExecutor = new LazyLoaderExecutor();

  private volatile boolean disabled;

  public Executor getLoaderExecutor() {
    return loaderExecutor;
  }

  /**
   * Create executor only if needed.
   */
  private class LazyLoaderExecutor implements Executor {
    @Override
    public void execute(Runnable command) {
      Executor ex;
      synchronized (lock) {
        checkClosed();
        if (loaderExecutor == this) {
          int threadCount = Runtime.getRuntime().availableProcessors();
          loaderExecutor = provideDefaultLoaderExecutor(threadCount);
        }
        ex = loaderExecutor;
      }
      ex.execute(command);
    }
  }

  private volatile Executor refreshExecutor;

  /**
   * Create executor only if needed.
   */
  private class LazyRefreshExecutor implements Executor {
    @Override
    public void execute(Runnable command) {
      Executor ex;
      synchronized (lock) {
        checkClosed();
        ex = loaderExecutor;
        refreshExecutor = ex;
      }
      ex.execute(command);
    }
  }

  protected final HashTable<K, V> hash;

  /**
   * False for int and long keyed caches, which keep the key in {@link Entry#hashCode} and no
   * key object. A field and not a virtual method, so the lookup has no virtual call when
   * caches with different key types are used.
   */
  private final boolean keyObjInEntry;

  private volatile boolean closing = true;

  protected CacheType keyType;

  protected CacheType valueType;

  @SuppressWarnings("unchecked")
  protected final ExceptionPropagator<? super K, ? super V> exceptionPropagator;

  Collection<CacheClosedListener> cacheClosedListeners = Collections.emptyList();

  private int featureBits;

  private static final int KEEP_AFTER_EXPIRED = 2;
  private static final int BACKGROUND_REFRESH = 16;
  private static final int MODIFICATION_TIME_NEEDED = 32;
  private static final int RECORD_MODIFICATION_TIME = 64;

  private final ThreadFactoryProvider threadFactoryProvider;

  protected final boolean isKeepAfterExpired() {
    return (featureBits & KEEP_AFTER_EXPIRED) > 0;
  }

  public final boolean isRefreshAhead() { return (featureBits & BACKGROUND_REFRESH) > 0; }

  /**
   * No need to update the entry last modification time.
   * False, if no time dependent expiry calculations are done.
   */
  protected final boolean isModificationTimeNeeded() { return (featureBits & MODIFICATION_TIME_NEEDED) > 0; }

  public final boolean isRecordModificationTime() { return (featureBits & RECORD_MODIFICATION_TIME) > 0; }

  private static int featureBit(int bitmask, boolean flag) {
    return flag ? bitmask : 0;
  }

  /**
   * Normally a cache itself logs nothing, so just construct when needed.
   * Not requesting the log at startup means that the potential log target
   * is not showing up in some management interfaces. This is intentional,
   * since if caches are created and closed dynamically, we would have a
   * memory leak, since logs can not be closed.
   */
  @Override
  public Log getLog() {
    return
      Log.getLog(Cache.class.getName() + '/' + manager.getName() + ":" + name);
  }

  /** called from CacheBuilder */
  public HeapCache(InternalCacheBuildContext<K, V> ctx) {
    this(ctx, true);
  }

  /**
   * @param keyObjInEntry false, if the entries keep the key in {@link Entry#hashCode}
   *                      and no key object
   */
  @SuppressWarnings("unchecked")
  protected HeapCache(InternalCacheBuildContext<K, V> ctx, boolean keyObjInEntry) {
    this.keyObjInEntry = keyObjInEntry;
    Cache2kConfig<K, V> cfg = ctx.getConfig();
    assert cfg.getValueType() != null;
    assert cfg.getKeyType() != null;
    valueType = cfg.getValueType();
    keyType = cfg.getKeyType();
    name = cfg.getName();
    manager = (CacheManagerImpl) ctx.getCacheManager();
    hash = createHashTable();
    clock = ctx.getTimeReference();
    featureBits =
      featureBit(KEEP_AFTER_EXPIRED, cfg.isKeepDataAfterExpired()) |
      featureBit(BACKGROUND_REFRESH, cfg.isRefreshAhead()) |
      featureBit(MODIFICATION_TIME_NEEDED, cfg.isRecordModificationTime()) |
      featureBit(RECORD_MODIFICATION_TIME, cfg.isRecordModificationTime());
    if (cfg.getLoader() != null) {
      Object obj = ctx.createCustomization(cfg.getLoader());
      CacheLoader<K, V> simpleLoader = (CacheLoader) obj;
      loader = simpleLoader instanceof AutoCloseable ?
        new ClosingLoaderAdapter<>(simpleLoader) :
        (key, startTime, currentEntry) -> simpleLoader.load(key);
    } else if (cfg.getAdvancedLoader() != null) {
      AdvancedCacheLoader<K, V> advanceLoader = ctx.createCustomization(cfg.getAdvancedLoader());
      loader =
        new InternalCache2kBuilder.WrappedAdvancedCacheLoader<>(this, advanceLoader);
    } else {
      loader = null;
    }
    exceptionPropagator =
      ctx.createCustomization(cfg.getExceptionPropagator(), DefaultExceptionPropagator.of(clock));
    metrics = ctx.createCustomization(ctx.internalConfig().getCommonMetrics());
    threadFactoryProvider =
      ctx.createCustomization(
        ctx.internalConfig().getThreadFactoryProvider());
    if (cfg.getLoaderExecutor() != null) {
      loaderExecutor = ctx.createCustomization(cfg.getLoaderExecutor());
    } else {
      if (cfg.getLoaderThreadCount() > 0) {
        loaderExecutor = provideDefaultLoaderExecutor(cfg.getLoaderThreadCount());
      }
    }
    refreshExecutor =
      ctx.createCustomization(cfg.getRefreshExecutor(), new LazyRefreshExecutor());
    executor = ctx.getExecutor();
  }

  String getThreadNamePrefix() {
    return "cache2k-loader-" + compactFullName(manager, name);
  }

  Executor provideDefaultLoaderExecutor(int threadCount) {
    int corePoolThreadSize = 0;
    return new ThreadPoolExecutor(corePoolThreadSize, threadCount,
      21, TimeUnit.SECONDS,
      new SynchronousQueue<>(),
      threadFactoryProvider.newThreadFactory(getThreadNamePrefix()),
      new ThreadPoolExecutor.AbortPolicy());
  }

  public void setTiming(Timing<K, V> rh) {
    timing = rh;
    if (!(rh instanceof TimeAgnosticTiming)) {
      featureBits = featureBits | featureBit(MODIFICATION_TIME_NEEDED, true);
    }
  }

  @Override
  public String getName() {
    return name;
  }

  @Override
  public CacheType getKeyType() { return keyType; }

  @Override
  public CacheType getValueType() { return valueType; }

  public void init() {
    assert manager != null;
    timing.setTarget(this);
    initWithoutTimerHandler();
  }

  public void initWithoutTimerHandler() {
    assert name != null;
    assert startedTime == 0;
    if (eviction.hasColdStorage()) {
      coldStorage = new ColdStorageSupport<>(this, metrics);
    }
    startedTime = clock.ticks();
    if (isRefreshAhead() && timing instanceof TimeAgnosticTiming) {
      throw new IllegalArgumentException("refresh ahead enabled, but no expiry variant defined");
    }
    closing = false;
  }

  @Override
  public void checkClosed() {
    if (closing) {
      throw new CacheClosedException(this);
    }
  }

  public final void clear() {
    executeWithGlobalLock((Supplier<Void>) () -> {
      clearLocalCache();
      return null;
    });
  }

  public final void clearLocalCache() {
    assert bigLockHold();
    long removed = eviction.removeAll();
    clearRemovedCnt += removed;
    clearCnt++;
    timing.cancelAll();
    hash.clearWhenLocked();
    clearedTime = clock.ticks();
  }

  /**
   * Preparation for shutdown. Cancel all pending timer jobs e.g. for
   * expiry/refresh or flushing the storage.
   */
  @Override
  public void cancelTimerJobs() {
    timing.cancelAll();
  }

  @Override
  public boolean isClosed() {
    return closing;
  }

  /**
   *
   * @throws CacheClosedException if cache is closed or closing is initiated by another thread.
   */
  public void closePart1() throws CacheClosedException {
    executeWithGlobalLock((Supplier<Void>) () -> {
      closing = true;
      return null;
    });
    cancelTimerJobs();
  }

  @Override
  public void close() {
    try {
      closePart1();
    } catch (CacheClosedException ex) {
      return;
    }
    CacheCloseContext ctx = new CacheCloseContext(this);
    closePart2(this, ctx);
    ctx.throwIfFailed();
  }

  /**
   * Close all parts, also when closing a part fails, the exceptions are collected in the
   * context. The cache is always removed from its manager, so the name can be used again.
   */
  void closePart2(InternalCache userCache, CacheCloseContext ctx) {
    ctx.closeCustomization(loaderExecutor, "loaderExecutor");
    executeWithGlobalLock((Supplier<Void>) () -> {
      ctx.run(() -> eviction.close(ctx));
      ctx.run(() -> timing.close(ctx));
      ctx.run(hash::close);
      ctx.closeCustomization(loader, "loader");
      ctx.closeCustomization(clock, "timeReference");
      for (CacheClosedListener s : cacheClosedListeners) {
        ctx.run(() -> Util.waitFor(s.onCacheClosed(userCache)));
      }
      manager.sendClosedEvent(userCache, ctx);
      manager.cacheClosed(userCache);
      return null;
    }, false);
  }

  @SuppressWarnings("unchecked")
  @Override
  public Iterator<CacheEntry<K, V>> iterator() {
    return new IteratorFilterEntry2Entry(this, iterateAllHeapEntries(), true);
  }

  /**
   * Filter out non valid entries and wrap each entry with a cache
   * entry object.
   */
  static class IteratorFilterEntry2Entry<K, V> implements Iterator<CacheEntry<K, V>> {

    final HeapCache<K, V> cache;
    final Iterator<Entry<K, V>> iterator;
    Entry entry;
    CacheEntry<K, V> lastEntry;
    final boolean filter;

    IteratorFilterEntry2Entry(HeapCache<K, V> c, Iterator<Entry<K, V>> it, boolean filter) {
      cache = c;
      iterator = it;
      this.filter = filter;
    }

    /**
     * Between hasNext() and next() an entry may be evicted or expired.
     * In practise we have to deliver a next entry if we return hasNext() with
     * true, furthermore, there should be no big gap between the calls to
     * hasNext() and next().
     */
    @Override
    public boolean hasNext() {
      if (entry != null) {
        return true;
      }
      if (iterator == null) {
        return false;
      }
      while (iterator.hasNext()) {
        Entry e = iterator.next();
        if (filter) {
          if (e.hasFreshData(cache.getClock())) {
            entry = e;
            return true;
          }
        } else {
          entry = e;
          return true;
        }
      }
      entry = null;
      return false;
    }

    @SuppressWarnings("unchecked")
    @Override
    public CacheEntry<K, V> next() {
      if (entry == null && !hasNext()) {
        throw new NoSuchElementException("not available");
      }
      lastEntry = cache.returnEntry(entry);
      entry = null;
      return lastEntry;
    }

    @Override
    public void remove() {
      if (lastEntry == null) {
        throw new IllegalStateException(
          "Unable to remove, hasNext() not called or previously removed");
      }
      cache.remove(lastEntry.getKey());
      lastEntry = null;
    }
  }

  /**
   * Increment the hit counter, because entry was accessed.
   *
   * <p>The hit counter is a dirty counter. In case of multiple CPU cores incrementing the
   * same entry counter, increments will be lost. For the functionality of the eviction algorithm
   * this is not a real loss, since still the most accessed entries will have more counts then the
   * others. On 32 bit systems word tearing may occur, see {@link Entry#hitCnt}, we do not
   * compensate for it.
   *
   * <p>The heap hit statistic counts every hit, it does not use the counter.
   *
   * <p>Using a 64 bit counter per entry is basically a big waste of memory. An old measurement
   * showed approximately 30% less performance with a 32 bit value, see OPEN.md.
   */
  public void recordHit(Entry e) {
    e.hitCnt++;
    metrics.heapHit();
  }

  @Override
  public @Nullable V get(K key) {
    int hc = spreadHash(key.hashCode());
    return getInternal(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /**
   * Implementation of {@link #get}. The key object is null for int and
   * long keyed caches.
   */
  protected final @Nullable V getInternal(@Nullable K key, int hc, long val) {
    if (loader == null) {
      return peekValue(key, hc, val);
    }
    return getLoading(key, hc, val);
  }

  /**
   * The hit path with a loader. The methods of the hit paths have at most 35 bytes of bytecode
   * ({@code MaxInlineSize}), so the JIT inlines them at every call site, whatever the profile
   * says at warmup; before, {@code lookupOrNewEntry} was inlined in some JVMs only, see
   * {@code doc/antipatterns/call-in-a-branch-cold-at-warmup.md}. A hit needs no new entry: the
   * lookup is the one of {@code peek}, not {@code lookupOrNewEntry}, which {@code put} uses too;
   * a phase of puts compiled it on its own with the insert, too big to be inlined here. The
   * miss and the rest are in {@link #getNotFresh}.
   */
  private @Nullable V getLoading(@Nullable K key, int hc, long val) {
    Entry<K, V> e = lookupEntry(key, hc, val);
    Object v = plainValue(e);
    if (v != null) {
      return (V) v;
    }
    return getNotFresh(key, hc, val, e);
  }

  /**
   * The value of the entry if it has one without a wrapper, else {@code null}: no entry, no
   * value, or a wrapper of an exception or a sharp expiry time.
   */
  static @Nullable Object plainValue(@Nullable Entry<?, ?> e) {
    if (e == null) {
      return null;
    }
    Object v = e.getRawValueOrWrapper();
    return v instanceof ValueWrapper ? null : v;
  }

  /** Not a plain hit: a miss, fresh data with a wrapper, a stub, a load. See {@link #getLoading} */
  private @Nullable V getNotFresh(@Nullable K key, int hc, long val, @Nullable Entry<K, V> e) {
    Entry.ProcessingOwner owner;
    if (e == null) {
      e = lookupOrNewEntry(key, hc, val);
    }
    for (; ; e = lookupOrNewEntryRestoring(key, hc, val)) {
      assert e != null;
      Object v = Entry.freshValueOrWrapper(e.getRawValueOrWrapper(), clock);
      if (v != null) {
        return returnValue(v);
      }
      if (restoreIfStub(e, key, hc, val) != e) {
        metrics.heapHitButNoRead();
        continue;
      }
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.heapHitButNoRead();
          metrics.goneSpin();
          continue;
        }
        if (e.hasFreshData(clock)) {
          return e.getValue();
        }
        owner = e.startProcessing(Entry.PROCESSING_LOAD);
        break;
      }
    }
    boolean finished = false;
    Object loadedValueOrException;
    try {
      loadedValueOrException = load(e, owner);
      finished = true;
    } finally {
      e.ensureAbort(owner, finished);
    }
    return returnValue(loadedValueOrException);
  }

  /**
   * Wrap entry in a separate object instance. We can return the entry directly, however we lock on
   * the entry object.
   */
  protected CacheEntry<K, V> returnEntry(ExaminationEntry<K, V> e) {
    if (e == null) {
      return null;
    }
    return returnCacheEntry(e);
  }

  @Override
  public String getEntryState(K key) {
    Entry e = lookupEntry(key);
    if (e == null) {
      return null;
    }
    synchronized (e) {
      return e.toString(this);
    }
  }

  /**
   * Construct a new CacheEntry for the cache client. We cannot return an internal
   * cache entry object since this it is mutable.
   */
  @Override
  public CacheEntry<K, V> returnCacheEntry(ExaminationEntry<K, V> entry) {
    return returnCacheEntry(entry.getKey(), entry.getValueOrException());
  }

  /**
   * In case of an exception we can return the wrapper directly since it
   * implements the CacheEntry interface and is immutable. If it is not a wrapper
   * we construct a CacheEntry object.
   */
  @SuppressWarnings("unchecked")
  public CacheEntry<K, V> returnCacheEntry(K key, Object valueOrException) {
    if (valueOrException instanceof ExceptionWrapper) {
      return (ExceptionWrapper<K, V>) valueOrException;
    }
    V value = (V) valueOrException;
    return new AbstractCacheEntry<K, V>() {
      @Override
      public K getKey() {
        return key;
      }

      @Override
      public V getValue() {
        return (V) value;
      }

      @Override
      public Throwable getException() {
        return null;
      }

      @Override
      public LoadExceptionInfo getExceptionInfo() {
        return null;
      }
    };
  }

  @Override
  public @Nullable CacheEntry<K, V> getEntry(K key) {
    return returnEntry(getEntryInternal(key));
  }

  protected ExaminationEntry<K, V> getEntryInternal(K key) {
    int hc = spreadHash(key.hashCode());
    return getEntryInternal(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /**
   * The entry, if it has fresh data, otherwise the result of the load, which might
   * not be stored in the entry if a put or remove neutralised the load.
   */
  protected ExaminationEntry<K, V> getEntryInternal(@Nullable K key, int hc, long val) {
    if (loader == null) {
      return peekEntryInternal(key, hc, val);
    }
    Entry<K, V> e;
    Entry.ProcessingOwner owner;
    for (e = lookupOrNewEntry(key, hc, val); ; e = lookupOrNewEntryRestoring(key, hc, val)) {
      assert e != null;
      if (e.hasFreshData(clock)) {
        return e;
      }
      if (restoreIfStub(e, key, hc, val) != e) {
        metrics.heapHitButNoRead();
        continue;
      }
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.heapHitButNoRead();
          metrics.goneSpin();
          continue;
        }
        if (e.hasFreshData(clock)) {
          return e;
        }
        owner = e.startProcessing(Entry.PROCESSING_LOAD);
        break;
      }
    }
    boolean finished = false;
    Object loadedValueOrException;
    try {
      loadedValueOrException = load(e, owner);
      finished = true;
    } finally {
      e.ensureAbort(owner, finished);
    }
    if (loadedValueOrException == null) {
      return null;
    }
    return new LoadResult<>(key != null ? key : keyObjFromEntry(e), loadedValueOrException);
  }

  /**
   * Result of a load, independent of the entry, which may be changed by a concurrent
   * operation or not hold the loaded value at all.
   */
  static final class LoadResult<K, V> implements ExaminationEntry<K, V> {
    private final K key;
    private final Object valueOrException;

    LoadResult(K key, Object valueOrException) {
      this.key = key;
      this.valueOrException = valueOrException;
    }

    @Override
    public K getKey() {
      return key;
    }

    @Override
    public Object getValueOrException() {
      return valueOrException;
    }

    @Override
    public Object getValueOrWrapper() {
      return valueOrException;
    }

    @Override
    public long getModificationTime() {
      return 0;
    }

    @Override
    public long getExpiryTime() {
      return 0;
    }
  }

  protected void finishLoadOrEviction(Entry<K, V> e, Entry.ProcessingOwner owner,
                                      Object valueOrWrapper, long expiryTime, long refreshTime) {
    assert Thread.holdsLock(e);
    assert e.isProcessingBy(owner);
    assert !isRecordModificationTime() || e.getModificationTime() != 0;
    setValueAndRestartTimer(e, valueOrWrapper, expiryTime, refreshTime);
    e.processingDone(owner);
  }

  /**
   * Set the value together with its expiry state, after starting the timer.
   */
  public final void setValueAndRestartTimer(Entry<K, V> e, Object valueOrWrapper,
                                            long expiryTime, long refreshTime) {
    assert Thread.holdsLock(e);
    e.setValueAndRawExpiry(valueOrWrapper, timing.stopStartTimer(e, expiryTime, refreshTime));
    checkIfImmediatelyExpired(e);
  }

  private void checkIfImmediatelyExpired(Entry<K, V> e) {
    final boolean expireImmediately = e.isExpiredState() || disabled;
    if (expireImmediately) {
      expireAndRemoveEventuallyAfterProcessing(e);
    }
  }

  /**
   * Remove the entry from the hash and the replacement list.
   * There is a race condition to catch: The eviction may run
   * in a parallel thread and may have already selected this
   * entry. The removal is counted as expired or virgin removal by the entry state.
   */
  protected boolean removeEntry(Entry<K, V> e) {
    int reason = e.isExpiredState() ? Eviction.REMOVED_EXPIRED :
      e.isVirgin() ? Eviction.REMOVED_VIRGIN : Eviction.REMOVED;
    return removeEntry(e, reason);
  }

  /**
   * Remove the entry from the hash and the replacement list.
   *
   * @param reason removal reason for the statistics, see {@link Eviction#REMOVED}
   */
  protected boolean removeEntry(Entry<K, V> e, int reason) {
    assert !bigLockHold();
    assert Thread.holdsLock(e);
    assert !e.isGone() : "removed once";
    timing.cancelExpiryTimer(e);
    int hc = spreadHashFromEntry(e);
    boolean removed;
    hash.lockSegment(hc);
    try {
      removed = hash.removeWithinLock(e, hc);
      assert !(clearedTime == 0) || removed;
      e.setGone();
      if (removed) {
        eviction.removeWithoutTriggeringEviction(e, reason);
      }
    } finally {
      hash.unlockSegment(hc);
    }
    checkForHashCodeChange(e);
    return removed;
  }

  @Override
  public @Nullable V peekAndPut(K key, V value) {
    int hc = spreadHash(key.hashCode());
    return peekAndPutInternal(key, hc, toStoredHashCodeOrKey(key, hc), value);
  }

  /**
   * Implementation of {@link #peekAndPut}. The key object is null for int and
   * long keyed caches.
   */
  protected final @Nullable V peekAndPutInternal(@Nullable K key, int hc, long val, V value) {
    boolean hasFreshData;
    Object previousValue = null;
    Entry<K, V> e;
    for (e = lookupOrNewEntryRestoring(key, hc, val); ;
         e = lookupOrNewEntryRestoring(key, hc, val)) {
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        hasFreshData = e.hasFreshData(clock);
        if (hasFreshData) {
          previousValue = e.getValueOrException();
        } else {
          if (e.isVirgin()) {
            metrics.peekMiss();
          } else {
            metrics.peekHitNotFresh();
          }
        }
        putValue(e, value);
      }
      return returnValue(previousValue);
    }
  }

  @Override
  public @Nullable V peekAndReplace(K key, V value) {
    int hc = spreadHash(key.hashCode());
    return peekAndReplaceInternal(key, hc, toStoredHashCodeOrKey(key, hc), value);
  }

  /**
   * Implementation of {@link #peekAndReplace}. The key object is null for int and
   * long keyed caches.
   */
  protected final @Nullable V peekAndReplaceInternal(@Nullable K key, int hc, long val, V value) {
    Entry<K, V> e;
    for (e = lookupEntryRestoring(key, hc, val); ;
         e = lookupEntryRestoring(key, hc, val)) {
      if (e == null) { break; }
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        if (e.hasFreshData(clock)) {
          Object previousValue = e.getValueOrException();
          putValue(e, value);
          return returnValue(previousValue);
        }
        break;
      }
    }
    metrics.peekMiss();
    return null;
  }

  /**
   * Update the value directly within entry lock. Since we did not start
   * entry processing we do not need to notify any waiting threads.
   */
  protected final void putValue(Entry<K, V> e, V value) {
    assert Thread.holdsLock(e);
    assert !e.isProcessing();
    if (!isModificationTimeNeeded()) {
      insertOrUpdateAndCalculateExpiry(e, value, 0, 0, null);
    } else {
      long t = clock.ticks();
      insertOrUpdateAndCalculateExpiry(e, value, t, t, null);
    }
  }

  @Override
  public boolean replace(K key, V newValue) {
    int hc = spreadHash(key.hashCode());
    return replaceInternal(key, hc, toStoredHashCodeOrKey(key, hc), false, null, newValue);
  }

  @Override
  public boolean replaceIfEquals(K key, V oldValue, V newValue) {
    int hc = spreadHash(key.hashCode());
    return replaceInternal(key, hc, toStoredHashCodeOrKey(key, hc), true, oldValue, newValue);
  }

  /**
   * replace if value matches. if value not matches, return the existing entry or the dummy entry.
   */
  protected final boolean replaceInternal(@Nullable K key, int hc, long val,
                                         boolean compare, V oldValue, V newValue) {
    for (Entry<K, V> e = lookupEntryRestoring(key, hc, val); ;
         e = lookupEntryRestoring(key, hc, val)) {
      if (e == null) {
        metrics.peekMiss();
        return false;
      }
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        if (!e.hasFreshData(clock)) {
          return false;
        }
        if (compare && !e.equalsValue(oldValue)) {
          return false;
        }
        putValue(e, newValue);
      }
      return true;
    }
  }

  /**
   * Return the entry, if it is in the cache, without invoking the
   * cache source.
   *
   * <p>The cache storage is asked whether the entry is present.
   * If the entry is not present, this result is cached in the local
   * cache.
   */
  protected final Entry<K, V> peekEntryInternal(K key) {
    int hc = spreadHash(key.hashCode());
    return peekEntryInternal(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  protected final Entry<K, V> peekEntryInternal(@Nullable K key, int hc, long val) {
    Entry<K, V> e = lookupEntry(key, hc, val);
    if (e == null) {
      metrics.peekMiss();
      return null;
    }
    if (e.hasFreshData(clock)) {
      return e;
    }
    return peekEntryNotFresh(e);
  }

  /**
   * The entry has no fresh data: a stub restores it, see
   * {@link #restoreForReader(Entry, Object, int, long)}. Out of the hit path.
   */
  protected @Nullable Entry<K, V> peekEntryNotFresh(Entry<K, V> e) {
    if (coldStorage != null) {
      return coldStorage.peekEntryNotFresh(e);
    }
    metrics.peekHitNotFresh();
    return null;
  }

  /**
   * Same as {@link #peekEntryInternal(Object, int, long)}, but returns the value, read with
   * the freshness check, or {@code null}.
   */
  @SuppressWarnings("unchecked")
  /** The hit path without a loader, small for the JIT, see {@link #getLoading} */
  private @Nullable V peekValue(@Nullable K key, int hc, long val) {
    Entry<K, V> e = lookupEntry(key, hc, val);
    if (e == null) {
      return peekMiss();
    }
    return peekHit(e);
  }

  private @Nullable V peekHit(Entry<K, V> e) {
    Object v = plainValue(e);
    if (v != null) {
      return (V) v;
    }
    return peekWrapped(e);
  }

  private @Nullable V peekMiss() {
    metrics.peekMiss();
    return null;
  }

  /** A value with a wrapper, or no fresh data, see {@link #peekValue} */
  private @Nullable V peekWrapped(Entry<K, V> e) {
    Object v = Entry.freshValueOrWrapper(e.getRawValueOrWrapper(), clock);
    if (v == null) {
      return peekValueNotFresh(e);
    }
    return returnValue(v);
  }

  /**
   * Hook, see {@link #peekEntryNotFresh(Entry)}. Only the entry as parameter: with key and hash
   * as parameters they stayed live across the lookup in {@code peekValue} and the JIT kept them
   * on the stack, 6 instructions and 4 loads more per hit, {@code get} without loader and
   * {@code peek} 2 to 4% slower ({@code CacheBench.getHit}, {@code peekHit}, 1000 entries).
   */
  protected @Nullable V peekValueNotFresh(Entry<K, V> e) {
    if (coldStorage != null) {
      return coldStorage.peekValueNotFresh(e);
    }
    metrics.peekHitNotFresh();
    return null;
  }

  @Override
  public boolean containsKey(K key) {
    int hc = spreadHash(key.hashCode());
    return containsKeyInternal(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /**
   * Implementation of {@link #containsKey}. The key object is null for int and
   * long keyed caches.
   */
  protected final boolean containsKeyInternal(@Nullable K key, int hc, long val) {
    Entry<K, V> e = lookupEntry(key, hc, val);
    if (e == null) {
      return false;
    }
    if (e.hasFreshData(clock)) {
      metrics.heapHitButNoRead();
      return true;
    }
    return containsKeyNotFresh(e);
  }

  /**
   * Hook, see {@link #peekEntryNotFresh(Entry)}. The hits are no reads.
   */
  protected boolean containsKeyNotFresh(Entry<K, V> e) {
    if (coldStorage != null) {
      return coldStorage.containsKeyNotFresh(e);
    }
    metrics.heapHitButNoRead();
    return false;
  }

  @Override
  public @Nullable V peek(K key) {
    int hc = spreadHash(key.hashCode());
    return peekInternal(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /**
   * Implementation of {@link #peek}. The key object is null for int and
   * long keyed caches.
   */
  protected final @Nullable V peekInternal(@Nullable K key, int hc, long val) {
    return peekValue(key, hc, val);
  }

  @Override
  public @Nullable CacheEntry<K, V> peekEntry(K key) {
    return returnEntry(peekEntryInternal(key));
  }

  /**
   * Code duplicates with {@link Cache#get(Object)}
   */
  @Override
  public V computeIfAbsent(K key, Function<? super K, ? extends V> function) {
    int hc = spreadHash(key.hashCode());
    return computeIfAbsentInternal(key, hc, toStoredHashCodeOrKey(key, hc), function);
  }

  /**
   * Implementation of {@link #computeIfAbsent}. The key object is null for int and
   * long keyed caches.
   */
  protected final V computeIfAbsentInternal(@Nullable K key, int hc, long val,
                                           Function<? super K, ? extends V> function) {
    Entry<K, V> e;
    Entry.ProcessingOwner owner;
    for (e = lookupOrNewEntryRestoring(key, hc, val); ;
         e = lookupOrNewEntryRestoring(key, hc, val)) {
      assert e != null;
      Object v = e.getRawValueOrWrapper();
      if (v != null && !(v instanceof ValueWrapper)) {
        return (V) v;
      }
      v = Entry.freshValueOrWrapper(v, clock);
      if (v != null) {
        return returnValue(v);
      }
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        if (e.hasFreshData(clock)) {
          return returnValue(e);
        }
        owner = e.startProcessing(Entry.PROCESSING_COMPUTE);
        break;
      }
    }
    metrics.peekMiss();
    K keyObj = key != null ? key : keyObjFromEntry(e);
    boolean finished = false;
    long t = 0, t0 = 0;
    V value;
    Object result;
    try {
      if (!isModificationTimeNeeded()) {
        value = function.apply(keyObj);
      } else {
        t0 = clock.ticks();
        value = function.apply(keyObj);
        if (!metrics.isDisabled()) {
          t = clock.ticks();
        }
      }
      synchronized (e) {
        insertOrUpdateAndCalculateExpiry(e, value, t0, t, null);
        e.processingDone(owner);
        result = e.getValueOrWrapper();
      }
      finished = true;
    } finally {
      e.ensureAbort(owner, finished);
    }
    return returnValue(result);
  }

  @Override
  public boolean putIfAbsent(K key, V value) {
    int hc = spreadHash(key.hashCode());
    return putIfAbsentInternal(key, hc, toStoredHashCodeOrKey(key, hc), value);
  }

  /**
   * Implementation of {@link #putIfAbsent}. The key object is null for int and
   * long keyed caches.
   */
  protected final boolean putIfAbsentInternal(@Nullable K key, int hc, long val, V value) {
    for (Entry<K, V> e = lookupOrNewEntryRestoring(key, hc, val); ;
         e = lookupOrNewEntryRestoring(key, hc, val)) {
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        if (e.hasFreshData(clock)) {
          return false;
        }
        metrics.peekMiss();
        putValue(e, value);
        return true;
      }
    }
  }

  @Override
  public void put(K key, V value) {
    int hc = spreadHash(key.hashCode());
    putInternal(key, hc, toStoredHashCodeOrKey(key, hc), value);
  }

  /**
   * Implementation of {@link #put}. The key object is null for int and
   * long keyed caches.
   */
  protected final void putInternal(@Nullable K key, int hc, long val, V value) {
    for (Entry<K, V> e = lookupOrNewEntry(key, hc, val); ;
         e = lookupOrNewEntry(key, hc, val)) {
      releaseIfStub(e, hc);
      synchronized (e) {
        e.waitForProcessingOrNeutralizeLoad();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        if (!e.isVirgin()) {
          metrics.heapHitButNoRead();
        }
        putValue(e, value);
      }
      return;
    }
  }

  @Override
  public boolean containsAndRemove(K key) {
    int hc = spreadHash(key.hashCode());
    return containsAndRemoveInternal(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /**
   * Implementation of {@link #containsAndRemove}. The key object is null for int and
   * long keyed caches.
   */
  protected final boolean containsAndRemoveInternal(@Nullable K key, int hc, long val) {
    for (Entry<K, V> e = lookupEntryNoHitRecordRestoring(key, hc, val); ;
         e = lookupEntryNoHitRecordRestoring(key, hc, val)) {
      if (e == null) {
        return false;
      }
      synchronized (e) {
        e.waitForProcessingOrNeutralizeLoad();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        boolean f = e.hasFreshData(clock);
        removeEntry(e);
        return f;
      }
    }
  }

  /**
   * Remove the object from the cache.
   */
  @Override
  public boolean removeIfEquals(K key, V value) {
    int hc = spreadHash(key.hashCode());
    return removeIfEqualsInternal(key, hc, toStoredHashCodeOrKey(key, hc), value);
  }

  /**
   * Implementation of {@link #removeIfEquals}. The key object is null for int and
   * long keyed caches.
   */
  protected final boolean removeIfEqualsInternal(@Nullable K key, int hc, long val, V value) {
    for (Entry<K, V> e = lookupEntryRestoring(key, hc, val); ;
         e = lookupEntryRestoring(key, hc, val)) {
      if (e == null) {
        metrics.peekMiss();
        return false;
      }
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        boolean f = e.hasFreshData(clock);
        if (f) {
          if (!e.equalsValue(value)) {
            return false;
          }
        } else {
          metrics.peekHitNotFresh();
          return false;
        }
        removeEntry(e);
        return true;
      }
    }
  }

  @Override
  public void remove(K key) {
    containsAndRemove(key);
  }

  public @Nullable V peekAndRemove(K key) {
    int hc = spreadHash(key.hashCode());
    return peekAndRemoveInternal(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /**
   * Implementation of {@link #peekAndRemove}. The key object is null for int and
   * long keyed caches.
   */
  protected final @Nullable V peekAndRemoveInternal(@Nullable K key, int hc, long val) {
    for (Entry<K, V> e = lookupEntryRestoring(key, hc, val); ;
         e = lookupEntryRestoring(key, hc, val)) {
      if (e == null) {
        metrics.peekMiss();
        return null;
      }
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        Object value = null;
        boolean f = e.hasFreshData(clock);
        if (f) {
          value = e.getValueOrException();
        } else {
          metrics.peekHitNotFresh();
        }
        removeEntry(e);
        return returnValue(value);
      }
    }
  }

  public Executor getRefreshExecutor() {
    return refreshExecutor;
  }

  public CompletableFuture<Void> loadAll(Iterable<? extends K> keys) {
    checkLoaderPresent();
    Set<K> keysToLoad = checkAllPresent(keys);
    if (keysToLoad.isEmpty()) { return CompletableFuture.completedFuture(null); }
    OperationCompletion completion = new OperationCompletion(keysToLoad);
    for (K k : keysToLoad) {
      executeLoader(completion, k, () -> extractException(getEntryInternal(k)));
    }
    return completion.getFuture();
  }

  @Override
  public CompletableFuture<Void> reloadAll(Iterable<? extends K> keys) {
    checkLoaderPresent();
    Set<K> keysToLoad = generateKeySet(keys);
    OperationCompletion completion = new OperationCompletion(keysToLoad);
    for (K k : keysToLoad) {
      executeLoader(completion, k, () -> extractException(loadAndReplace(k)));
    }
    return completion.getFuture();
  }

  /** null is legal, if loaded value is immediate*/
  Throwable extractException(ExaminationEntry<K, V> e) {
    if (e != null) {
      Object v = e.getValueOrExceptionNoAccess();
      if (v instanceof ExceptionWrapper) {
        return ((ExceptionWrapper<?, ?>) v).getException();
      }
    }
    return null;
  }

  void executeLoader(OperationCompletion<K> completion, K key, Callable<Throwable> action) {
    Runnable r = () -> {
      Throwable exception;
      try {
        exception = action.call();
      } catch (CacheClosedException happens) {
        exception = happens;
      } catch (Throwable internalException) {
        getLog().warn("Loader exception", internalException);
        internalExceptionCnt++;
        exception = internalException;
      }
      completion.complete(key, exception);
    };
    executeLoader(r);
  }

  /**
   * Execute with loader executor and back pressure.
   * In case the execution is rejected because there are not enough threads available, the
   * task is executed in the calling thread to produce back pressure. If callers should never
   * block upon a {@code loadAll} the executor must have a unbound queue.
   */
  public void executeLoader(Runnable r) {
    try {
      loaderExecutor.execute(r);
    } catch (RejectedExecutionException ex) {
      r.run();
    }
  }

  /**
   * Generate a set of unique keys from the iterable. Optimize if its already a
   * set or an collection.
   */
  public static <K> Set<K> generateKeySet(Iterable<? extends K> keys) {
     if (keys instanceof Collection) {
      if (keys instanceof Set) {
        return (Set<K>) keys;
      }
      return new HashSet<>(((Collection<? extends K>) keys));
    }
    Set<K> keySet = new HashSet<>();
    for (K k : keys) {
      keySet.add(k);
    }
    return keySet;
  }

  /**
   * Checks for entries being present and fresh. Used by {@code loadAll} and {@code prefetchAll}
   *
   * @param keys keys to check for
   * @return keys not present in the cache
   */
  public Set<K> checkAllPresent(Iterable<? extends K> keys) {
    Set<K> keysToLoad = new HashSet<>();
    for (K k : keys) {
      int hc = spreadHash(k.hashCode());
      long val = toStoredHashCodeOrKey(k, hc);
      Entry<K, V> e = lookupEntryNoHitRecord(k, hc, val);
      if (e != null && !e.hasFreshData(clock)) {
        e = restoreIfStub(e, k, hc, val);
      }
      if (e == null || !e.hasFreshData(clock)) {
        keysToLoad.add(k);
      }
    }
    return keysToLoad;
  }

  /**
   * Always fetch the value from the source. That is a copy of getEntryInternal
   * without freshness checks.
   */
  protected ExaminationEntry<K, V> loadAndReplace(K key) {
    Entry<K, V> e;
    Entry.ProcessingOwner owner;
    for (e = lookupOrNewEntry(key); ; e = lookupOrNewEntryRestoring(key)) {
      if (e.isStub()) {
        continue;
      }
      synchronized (e) {
        e.waitForProcessing();
        if (e.isEvicted()) {
          metrics.goneSpin();
          continue;
        }
        owner = e.startProcessing(Entry.PROCESSING_LOAD);
        break;
      }
    }
    boolean finished = false;
    Object loadedValueOrException;
    try {
      loadedValueOrException = load(e, owner);
      finished = true;
    } finally {
      e.ensureAbort(owner, finished);
    }
    return new LoadResult<>(key, loadedValueOrException);
  }

  /**
   * Lookup or create a new entry. The new entry is created, because we need
   * it for locking within the data fetch.
   */
  protected Entry<K, V> lookupOrNewEntry(K key) {
    int hc = spreadHash(key.hashCode());
    return lookupOrNewEntry(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  protected Entry<K, V> lookupOrNewEntry(K key, int hc, long val) {
    Entry<K, V> e = lookupEntry(key, hc, val);
    if (e == null) {
      return insertNewEntry(key, hc, val);
    }
    return e;
  }

  protected Entry<K, V> lookupOrNewEntryNoHitRecord(K key) {
    int hc = spreadHash(key.hashCode());
    Entry<K, V> e = lookupEntryNoHitRecord(key, hc, toStoredHashCodeOrKey(key, hc));
    if (e == null) {
      e = insertNewEntry(key, hc, toStoredHashCodeOrKey(key, hc));
    }
    return e;
  }

  /**
   * @see #lookupEntryNoHitRecordRestoring(Object, int, long)
   */
  protected Entry<K, V> lookupOrNewEntryRestoring(K key) {
    int hc = spreadHash(key.hashCode());
    return lookupOrNewEntryRestoring(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /**
   * @see #lookupOrNewEntryRestoring(Object)
   */
  protected Entry<K, V> lookupOrNewEntryRestoring(K key, int hc, long val) {
    Entry<K, V> e = lookupEntryRestoring(key, hc, val);
    if (e == null) {
      return insertNewEntry(key, hc, val);
    }
    return e;
  }

  /**
   * @see #lookupOrNewEntryRestoring(Object)
   */
  protected Entry<K, V> lookupOrNewEntryNoHitRecordRestoring(K key) {
    int hc = spreadHash(key.hashCode());
    long val = toStoredHashCodeOrKey(key, hc);
    Entry<K, V> e = lookupEntryNoHitRecordRestoring(key, hc, val);
    if (e == null) {
      e = insertNewEntry(key, hc, val);
    }
    return e;
  }

  @SuppressWarnings("unchecked")
  public static <V> V returnValue(Object valueOrWrapper) {
    if (valueOrWrapper instanceof ValueWrapper) {
      return ((ValueWrapper<V>) valueOrWrapper).getValue();
    }
    return (V) valueOrWrapper;
  }

  @SuppressWarnings("unchecked")
  protected V returnValue(Entry<K, V> e) {
    assert e != null;
    Object v = e.getValueOrWrapper();
    if (v instanceof ValueWrapper) {
      return ((ValueWrapper<V>) v).getValue();
    }
    return (V) v;
  }

  protected Entry<K, V> lookupEntry(K key) {
    int hc = spreadHash(key.hashCode());
    return lookupEntry(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /** @see #lookupEntryRestoring(Object, int, long) */
  protected final Entry<K, V> lookupEntryRestoring(K key) {
    int hc = spreadHash(key.hashCode());
    return lookupEntryRestoring(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  protected Entry<K, V> lookupEntryNoHitRecord(K key) {
    int hc = spreadHash(key.hashCode());
    return lookupEntryNoHitRecord(key, hc, toStoredHashCodeOrKey(key, hc));
  }

  protected final Entry<K, V> lookupEntry(K key, int hc, long val) {
    Entry<K, V> e = lookupEntryNoHitRecord(key, hc, val);
    if (e != null) {
      recordHit(e);
      return e;
    }
    return null;
  }

  /**
   * A stub is returned as is, so a hit has no check for it. A stub has no fresh data and is
   * handled where an operation finds no fresh data anyway: with the entry lock it is gone and
   * the operation looks up again ({@link #lookupEntryNoHitRecordRestoring}), a reader without lock
   * calls {@link #restoreForReader(Entry, Object, int, long)}. An entry that became a stub
   * after the lookup takes the same path.
   */
  protected final Entry<K, V> lookupEntryNoHitRecord(K key, int hc, long val) {
    return hash.lookup(keyObjInEntry ? key : null, hc, val);
  }

  /**
   * After the entry was found gone with the entry lock held: removed, or a stub, which is
   * restored. Called without a lock held.
   */
  protected final Entry<K, V> lookupEntryNoHitRecordRestoring(K key, int hc, long val) {
    Entry<K, V> e = hash.lookup(keyObjInEntry ? key : null, hc, val);
    return e != null ? restoreIfStub(e, key, hc, val) : null;
  }

  /**
   * @see #lookupEntryNoHitRecordRestoring(Object, int, long)
   */
  protected final Entry<K, V> lookupEntryRestoring(K key, int hc, long val) {
    Entry<K, V> e = lookupEntryNoHitRecordRestoring(key, hc, val);
    if (e != null) {
      recordHit(e);
    }
    return e;
  }

  /**
   * A stub: an entry that stays in the hash table while its data is kept in a cold storage, see
   * {@link ColdStorageSupport}. Returns the current entry of the key after the data is restored,
   * the same entry, or {@code null}. Called without a lock held, only on paths without fresh
   * data and in the first lookup of a key operation that needs the data, never on a hit.
   */
  protected @Nullable Entry<K, V> restoreIfStub(Entry<K, V> e, @Nullable K key, int hc,
                                                long val) {
    return coldStorage != null ? coldStorage.restoreIfStub(e, key, hc, val) : e;
  }

  /**
   * A write that does not read the old content found a stub, see
   * {@link ColdStorageSupport#releaseStub}: its address goes back to the cold storage and it
   * becomes a live entry without data, like a new entry. Runs the eviction that the entry needs.
   * Called without a lock held, the caller locks the entry afterwards and checks
   * {@link Entry#isEvicted()} as usual, a clear may have removed it.
   */
  final void releaseIfStub(Entry<K, V> e, int hc) {
    if (coldStorage == null || !e.isStub()) {
      return;
    }
    boolean evict;
    synchronized (e) {
      evict = coldStorage.releaseStub(e, hc);
    }
    if (evict) {
      eviction.evictEventually();
    }
  }

  /** See {@link #releaseIfStub(Entry, int)}, the hash from the entry */
  final void releaseIfStub(Entry<K, V> e) {
    if (coldStorage != null && e.isStub()) {
      releaseIfStub(e, spreadHashFromEntry(e));
    }
  }

  /**
   * For a reader without lock that found no fresh data: like
   * {@link #restoreIfStub(Entry, Object, int, long)}, and records the hit on the restored
   * entry, so a reader does not report a miss while the data is kept elsewhere.
   */
  protected @Nullable Entry<K, V> restoreForReader(Entry<K, V> e, @Nullable K key, int hc,
                                                   long val) {
    return coldStorage != null ? coldStorage.restoreForReader(e, key, hc, val) : e;
  }

  /**
   * Drops the cold storage first, otherwise an operation on a removed key would restore it.
   */
  @Override
  public void removeAll() {
    if (coldStorage != null) {
      coldStorage.dropColdStorage();
    }
    super.removeAll();
  }

  @Override
  public boolean evictToColdStorage(Entry<K, V> e, AbstractEviction segment) {
    if (coldStorage == null) {
      removeEntryForEviction(e);
      return false;
    }
    return coldStorage.evictToColdStorage(e, segment);
  }

  @Override
  public long dropStubOf(@Nullable Object key, long hashCode) {
    return coldStorage != null ? coldStorage.dropStubOf(key, hashCode) : NO_STUB;
  }

  @Override
  public int getClearOrCloseCount() {
    return hash.getClearOrCloseCount();
  }

  /** For testing: the stubs of the cold storage, {@code null} without */
  @Nullable ColdStorageSupport<K, V> getColdStorageSupport() {
    return coldStorage;
  }

  public final @Nullable Entry<K, V> restoreForReader(Entry<K, V> e, K key) {
    int hc = spreadHash(key.hashCode());
    return restoreForReader(e, key, hc, toStoredHashCodeOrKey(key, hc));
  }

  /**
   * Insert new entry in all structures (hash and eviction). The insert at the eviction
   * needs to be done under the same lock, to allow a check of the consistency.
   */
  protected Entry<K, V> insertNewEntry(K key, int hc, long val) {
    Entry<K, V> e = newEntry(key, val);
    Entry<K, V> e2;
    assert e.isVirgin();
    int evictionHint = e.intHash();
    Object pendingEviction = eviction.evictEventuallyBeforeInsertOnSegment(evictionHint);
    try {
      synchronized (e) {
        int clearCount;
        hash.lockSegment(hc);
        try {
          e2 = hash.insertWithinLock(e, hc, val);
          clearCount = hash.getClearOrCloseCount();
        } finally {
          hash.unlockSegment(hc);
        }
        if (e == e2) {
          Object pending = pendingEviction;
          pendingEviction = null;
          eviction.submitWithoutTriggeringEviction(e, pending);
          if (hash.getClearOrCloseCount() != clearCount) {
            eviction.removeWithoutTriggeringEviction(e, Eviction.REMOVED_VIRGIN);
          }
        }
      }
    } finally {
      eviction.completeEviction(evictionHint, pendingEviction);
    }
    hash.checkExpand(hc, eviction.getPeakInFlightWithoutLock());
    return e2;
  }

  /**
   * Remove the entry from the hash table. The entry is already removed from the replacement list.
   * Stop the timer, if needed. The remove races with a clear. The clear
   * is not updating each entry state to e.isGone() but just drops the whole hash table instead.
   *
   * <p>With completion of the method the entry content is no more visible. "Nulling" out the key
   * or value of the entry is incorrect, since there can be another thread which is just about to
   * return the entry contents.
   */
  public void removeEntryForEviction(Entry<K, V> e) {
    assert Thread.holdsLock(e);
    assert !e.isProcessing() &&  !e.isGone();
    boolean f = hash.remove(e);
    assert !(clearedTime == 0) || f;
    checkForHashCodeChange(e);
    timing.cancelExpiryTimer(e);
    e.setGone();
  }

  /**
   * Check whether the key was modified during the stay of the entry in the cache.
   * We only need to check this when the entry is removed, since we expect that if
   * the key has changed, the stored hash code in the cache will not match any more and
   * the item is evicted very fast.
   */
  public final void checkForHashCodeChange(Entry<K, V> e) {
    K key = keyObjFromEntry(e);
    if (toStoredHashCodeOrKey(key, spreadHash(key.hashCode())) != e.hashCode) {
      if (keyMutationCnt ==  0) {
        logKeyMutation(getLog(), e.getKey());
      }
      keyMutationCnt++;
    }
  }

  static void logKeyMutation(Log log, Object key) {
    log.warn("Key mismatch! Key hashcode changed! keyClass=" + key.getClass().getName());
    try {
      String s = key.toString();
      if (s != null) {
        log.warn("Key mismatch! key.toString(): " + s);
      }
    } catch (Throwable t) {
      log.warn("Key mismatch! key.toString() threw exception", t);
    }
  }

  /**
   * Completion time of the load is needed for statistics and for the refresh ahead policy.
   */
  private boolean isLoadCompletedTimeNeeded() {
    return (!metrics.isDisabled() || timing.hasRefreshAheadPolicy()) && isModificationTimeNeeded();
  }

  @SuppressWarnings("unchecked")
  /**
   * @param owner the owner of the processing, the load stores its result only as long as it is
   *              the owner, see {@link Entry#waitForProcessingOrNeutralizeLoad()}
   */
  protected Object load(Entry<K, V> e, Entry.ProcessingOwner owner) {
    V v;
    long t0 = !isModificationTimeNeeded() ? 0 : clock.ticks();
    try {
      checkLoaderPresent();
      if (e.isVirgin()) {
        v = loader.load(keyObjFromEntry(e), t0, null);
      } else {
        v = loader.load(keyObjFromEntry(e), t0, e);
      }
    } catch (Throwable ouch) {
      long t = t0;
      if (isLoadCompletedTimeNeeded()) {
        t = clock.ticks();
      }
      return loadGotException(e, owner, t0, t, ouch);
    }
    long t = t0;
    if (isLoadCompletedTimeNeeded()) {
      t = clock.ticks();
    }
    return insertOrUpdateAndCalculateExpiry(e, v, t0, t, owner);
  }

  /**
   *
   * @param e
   * @param t0 load start time
   * @param t
   * @param wrappedException
   * @return exception wrapper or previous value if suppressed
   */
  @SuppressWarnings("unchecked")
  private Object loadGotException(Entry<K, V> e, Entry.ProcessingOwner owner, long t0, long t,
                                  Throwable wrappedException) {
    ExceptionWrapper<K, V> exceptionWrapper =
      new ExceptionWrapper(keyObjFromEntry(e), wrappedException, t0, e, exceptionPropagator);
    long expiry = 0;
    long refreshTime = 0;
    boolean suppressException = false;
    HeapLoadContext refreshCtx = null;
    try {
      if (e.isValidOrExpiredAndNoException() && e.getValueOrExceptionNoAccess() != null) {
        expiry = timing.suppressExceptionUntil(e, exceptionWrapper);
      }
      if (expiry > t0) {
        suppressException = true;
      } else {
        expiry = timing.cacheExceptionUntil(e, exceptionWrapper);
      }
      exceptionWrapper = new ExceptionWrapper<>(exceptionWrapper, Math.abs(expiry));
      if (expiry != 0 && timing.hasRefreshAheadPolicy()) {
        refreshCtx = new HeapLoadContext(e, null, t0, t, suppressException, expiry);
        refreshTime = timing.calculateRefreshTimeAfterException(exceptionWrapper, refreshCtx);
      }
    } catch (Exception ex) {
      return resiliencePolicyException(e, owner, t0, t, new ResiliencePolicyException(ex), null);
    }
    Object loadResult;
    synchronized (e) {
      if (!e.isProcessingBy(owner)) {
        return neutralizedLoadResult(e, exceptionWrapper, t0, t);
      }
      assert e.isProcessing();
      assert !e.isGone();
      if (refreshTime > 0 && refreshCtx != null) {
        refreshCtx.storeUserData();
      }
      insertUpdateStats(e, (V) exceptionWrapper, t0, t, true, expiry, suppressException);
      Object newValueOrWrapper;
      if (suppressException) {
        e.setSuppressedLoadExceptionInformation(exceptionWrapper);
        loadResult = e.getValueOrException();
        newValueOrWrapper = e.getValueOrWrapper();
      } else {
        if (isRecordModificationTime()) {
          e.setModificationTime(t0);
        }
        newValueOrWrapper = exceptionWrapper;
        loadResult = exceptionWrapper;
      }
      finishLoadOrEviction(e, owner, newValueOrWrapper, expiry, refreshTime);
    }
    return loadResult;
  }

  /**
   * Exception from the resilience policy. We have two exceptions now. One from the loader or
   * the expiry policy, one from the resilience policy. We propagate the more severe one from
   * the resilience policy.
   */
  @SuppressWarnings("unchecked")
  private Object resiliencePolicyException(Entry<K, V> e, Entry.ProcessingOwner owner,
                                           long t0, long t, Throwable exception,
                                           @Nullable HeapLoadContext refreshCtx) {
    ExceptionWrapper<K, V> value =
      new ExceptionWrapper(keyObjFromEntry(e), exception, t0, e, exceptionPropagator);
    return insert(e, value, t0, t, owner, 0, 0, refreshCtx);
  }

  private void checkLoaderPresent() {
    if (!isLoaderPresent()) {
      throw new UnsupportedOperationException("loader not set");
    }
  }

  @Override
  public boolean isLoaderPresent() {
    return loader != null;
  }

  @Override
  public boolean isWeigherPresent() {
    return eviction.isWeigherPresent();
  }

  /**
   * Calculate the next refresh time if a timer / expiry is needed and call insert.
   *
   * @param loadOwner the owner of the processing for a load, {@code null} for a put, see
   *                  {@link #load(Entry, Entry.ProcessingOwner)}
   * @return Value v or exception wrapper
   */
  protected final Object insertOrUpdateAndCalculateExpiry(Entry<K, V> e, V v, long t0, long t,
                                                          Entry.@Nullable ProcessingOwner loadOwner) {
    boolean load = loadOwner != null;
    assert t0 != 0 || t == 0;
    assert !(v instanceof ExceptionWrapper);
    long expiry;
    long refreshTime = 0;
    HeapLoadContext refreshCtx = null;
    try {
      expiry = timing.calculateExpiry(e, v, t0);
      if (load && expiry != 0 && timing.hasRefreshAheadPolicy()) {
        refreshCtx = new HeapLoadContext(e, v, t0, t, false, expiry);
        refreshTime = timing.calculateRefreshTime(refreshCtx);
        if (refreshTime > 0) {
          refreshCtx.minimumAccessCount =
            timing.calculateMinimumAccessCount(refreshCtx, refreshTime);
        }
      }
    } catch (Exception ex) {
      RuntimeException wrappedException = new ExpiryPolicyException(ex);
      if (load) {
        return loadGotException(e, loadOwner, t0, t, wrappedException);
      }
      insertUpdateStats(e, v, t0, t, load, Long.MAX_VALUE, false);
      throw wrappedException;
    }
    return insert(e, v, t0, t, loadOwner, expiry, refreshTime, refreshCtx);
  }

  /**
   * Context for the refresh ahead policy for the initial load. Refresh ahead is
   * always processed via {@link EntryAction}. Data set by the policy is stored in
   * the entry via {@link #storeUserData()} when the entry is updated within the entry lock.
   */
  private class HeapLoadContext implements RefreshAheadPolicy.RefreshContext<K, V, Object> {

    private final Entry<K, V> e;
    private final @Nullable V value;
    private final long t0;
    private final long t;
    private final boolean suppressedLoadException;
    private final long expiry;
    private @Nullable Object userData;
    private boolean userDataSet;
    /** Calculated by the policy outside the entry lock */
    int minimumAccessCount;

    HeapLoadContext(Entry<K, V> e, @Nullable V value, long t0, long t,
                    boolean suppressedLoadException, long expiry) {
      this.e = e;
      this.value = value;
      this.t0 = t0;
      this.t = t;
      this.suppressedLoadException = suppressedLoadException;
      this.expiry = expiry;
    }

    @Override
    public K getKey() {
      return e.getKey();
    }

    /**
     * The loaded value, only called by the policy after a successful load.
     */
    @Override
    public V getValue() {
      assert value != null;
      return value;
    }

    /**
     * Same as {@link EntryAction#getCurrentEntry()}. The entry is not yet updated and
     * blocked for processing.
     */
    @Override
    public @Nullable CacheEntry<K, V> getCurrentEntry() {
      return e.isValidOrExpiredAndNoException() ? e.getInspectionEntry() : null;
    }

    @Override
    public boolean isExceptionSuppressed() {
      return suppressedLoadException;
    }

    @Override
    public long getStartTime() {
      return t0;
    }

    @Override
    public long getCompletedTime() {
      return t;
    }

    @Override
    public long getCurrentTime() {
      return t;
    }

    @Override
    public long getExpiryTime() {
      return Math.abs(expiry);
    }

    /**
     * Always false, since this is only used for the initial load.
     */
    @Override
    public boolean wasAccessed() {
      return false;
    }

    /**
     * Always false, since this is only used for the initial load.
     */
    @Override
    public boolean isRefreshAhead() {
      return false;
    }

    @Override
    public @Nullable Object getUserData() {
      if (userDataSet) {
        return userData;
      }
      synchronized (e) {
        return e.getRefreshAheadPolicyData();
      }
    }

    @Override
    public void setUserData(@Nullable Object data) {
      userData = data;
      userDataSet = true;
    }

    void storeUserData() {
      assert Thread.holdsLock(e);
      if (userDataSet) {
        e.setRefreshAheadPolicyData(userData);
      }
    }

  }

  public RuntimeException returnNullValueDetectedException() {
    return new NullPointerException("Null values in the cache are not permitted.");
  }

  protected final Object insert(Entry<K, V> e, Object valueOrException, long t0, long t,
                                Entry.@Nullable ProcessingOwner loadOwner, long expiry,
                                long refreshTime, @Nullable HeapLoadContext refreshCtx) {
    boolean load = loadOwner != null;
    if (load) {
      if (valueOrException == null && expiry != 0) {
        return loadGotException(e, loadOwner, t0, t, returnNullValueDetectedException());
      }
      synchronized (e) {
        if (!e.isProcessingBy(loadOwner)) {
          return neutralizedLoadResult(e, valueOrException, t0, t);
        }
        assert e.isProcessing() && !e.isGone();
        if (isRecordModificationTime()) {
          e.setModificationTime(t0);
        }
        insertUpdateStats(e, valueOrException, t0, t, load, expiry, false);
        Object wrappedValue = valueOrException;
        if (refreshTime > 0 && refreshCtx != null) {
          wrappedValue =
            AccessWrapper.of(e, (V) valueOrException, refreshCtx.minimumAccessCount);
          refreshCtx.storeUserData();
        }
        e.resetSuppressedLoadExceptionInformation();
        finishLoadOrEviction(e, loadOwner, wrappedValue, expiry, refreshTime);
      }
    } else {
      if (valueOrException == null) {
        throw returnNullValueDetectedException();
      }
      assert Thread.holdsLock(e);
      if (isRecordModificationTime()) {
        e.setModificationTime(t0);
      }
      e.resetSuppressedLoadExceptionInformation();
      insertUpdateStats(e, valueOrException, t0, t, load, expiry, false);
      setValueAndRestartTimer(e, valueOrException, expiry, refreshTime);
    }
    return valueOrException;
  }

  /**
   * A put or remove neutralised the load while the loader was running. The loaded value is
   * not stored, the write took its place. End the processing of the load and return the
   * current value if the entry has fresh data, otherwise the loaded value or exception, so the
   * caller gets data without a second load. The load is counted, the loader was called.
   */
  private Object neutralizedLoadResult(Entry<K, V> e, Object loadedValueOrException,
                                       long t0, long t) {
    assert Thread.holdsLock(e);
    if (loadedValueOrException instanceof ExceptionWrapper) {
      metrics.loadException();
    }
    metrics.readThrough(t - t0);
    return !e.isGone() && e.hasFreshData(clock) ?
      e.getValueOrException() : loadedValueOrException;
  }

  private void insertUpdateStats(Entry<K, V> e, Object valueOrException, long t0, long t, boolean load,
                                 long expiryTime, boolean suppressException) {
    if (load) {
      if (suppressException) {
        metrics.suppressedException();
      } else {
        if (valueOrException instanceof ExceptionWrapper) {
          metrics.loadException();
        }
      }
      long millis = t - t0;
      if (e.isVirgin()) {
        metrics.readThrough(millis);
      } else {
        metrics.explicitLoad(millis);
      }
    } else {
      if (expiryTime != 0) {
        metrics.putNewEntry();
      }
    }
    assert !e.isGone();
  }

  @SuppressWarnings("unchecked")
  @Override
  public void timerEventRefresh(Entry<K, V> e, Object task) {
    metrics.timerEvent();
    synchronized (e) {
      if (e.getTask() != task) { return; }
      assert !e.isGone();
    }
    try {
      refreshExecutor.execute(createFireAndForgetAction(e, Operations.SINGLETON.refresh));
    } catch (RejectedExecutionException ex) {
      metrics.refreshRejected();
      synchronized (e) {
        if (e.getTask() != task) { return; }
        if (!rescheduleExpiryAfterRejectedRefresh(e)) {
          expireEntry(e);
        }
      }
    }
  }

  /**
   * A refresh was rejected because of missing resources. The refresh ahead time may be before
   * the expiry time, so expire the entry at its expiry time, if not reached yet.
   *
   * @return {@code true} if the expiry was scheduled, {@code false} if the expiry time is reached
   */
  public boolean rescheduleExpiryAfterRejectedRefresh(Entry<K, V> e) {
    assert Thread.holdsLock(e);
    long rawExpiry = e.getRawExpiry();
    boolean expiryTimeInFuture = (rawExpiry >= Entry.DATA_VALID || rawExpiry < 0)
      && Math.abs(rawExpiry) > clock.ticks();
    if (!expiryTimeInFuture) {
      return false;
    }
    e.setRawExpiry(timing.stopStartTimer(e, rawExpiry, 0));
    return true;
  }

  @Override
  public void logAndCountInternalException(String text, Throwable exception) {
    synchronized (lock) {
      internalExceptionCnt++;
    }
    getLog().warn(text, exception);
  }

  @Override
  public void timerEventExpireEntry(Entry<K, V> e, Object task) {
    metrics.timerEvent();
    synchronized (e) {
      if (e.getTask() != task) { return; }
      expireEntry(e);
    }
  }

  private void expireEntry(Entry<K, V> e) {
    assert Thread.holdsLock(e);
    assert !e.isGone() && !e.isExpiredState();
    assert clock.ticks() >= Math.abs(e.getRawExpiry());
    try {
      if (e.isGone() || e.isExpiredState()) {
        return;
      }
      e.setRawExpiry(Entry.EXPIRED);
      expireAndRemoveEventually(e);
    } catch (CacheClosedException ignore) { }
  }

  /**
   * Remove expired from heap and increment statistics. The entry is not removed when
   * there is processing going on in parallel.
   *
   * @see #expireAndRemoveEventuallyAfterProcessing(Entry)
   */
  private void expireAndRemoveEventually(Entry<K, V> e) {
    assert Thread.holdsLock(e);
    assert e.isExpiredState();
    if (isKeepAfterExpired() || e.isProcessing()) {
      metrics.expiredKept();
    } else {
      removeEntry(e);
    }
  }

  /**
   * Remove expired from heap and increment statistics. This is at the end of processing,
   * if entry is immediately expired.
   *
   * @see #expireAndRemoveEventually
   */
  private void expireAndRemoveEventuallyAfterProcessing(Entry<K, V> e) {
    assert Thread.holdsLock(e);
    assert e.isExpiredState() || disabled;
    if (isKeepAfterExpired()) {
      metrics.expiredKept();
    } else {
      removeEntry(e);
    }
  }

  /**
   * Returns all cache entries within the heap cache. Entries that
   * are expired or contain no valid data are not filtered out.
   */
  public final ConcurrentEntryIterator<K, V> iterateAllHeapEntries() {
    return new ConcurrentEntryIterator<>(this);
  }

  /**
   * JSR107 bulk interface. The behaviour is compatible to the JSR107 TCK. We also need
   * to be compatible to the exception handling policy, which says that the exception
   * is to be thrown when most specific. So exceptions are only thrown, when the value
   * which has produced an exception is requested from the map.
   */
  public Map<K, V> getAll(Iterable<? extends K> inputKeys) {
    Map<K, Object> map = new HashMap<>();
    for (K k : inputKeys) {
      ExaminationEntry<K, V> e = getEntryInternal(k);
      if (e != null) {
        map.put(k, e.getValueOrException());
      }
    }
    return convertValueMap(map);
  }

  public Map<K, V> convertValueMap(Map<K, Object> map) {
    return new MapValueConverterProxy<K, V, Object>(map) {
      @Override
      protected V convert(Object v) {
        return returnValue(v);
      }
    };
  }

  public Map<K, V> convertCacheEntry2ValueMap(Map<K, CacheEntry<K, V>> map) {
    return new MapValueConverterProxy<K, V, CacheEntry<K, V>>(map) {
      @Override
      protected V convert(CacheEntry<K, V> v) {
        return v.getValue();
      }
    };
  }

  public Map<K, V> peekAll(Iterable<? extends K> inputKeys) {
    Map<K, Object> map = new HashMap<>();
    for (K k : inputKeys) {
      ExaminationEntry<K, V> e = peekEntryInternal(k);
      if (e != null) {
        map.put(k, e.getValueOrException());
      }
    }
    return convertValueMap(map);
  }

  public void putAll(Map<? extends K, ? extends V> valueMap) {
    for (Map.Entry<? extends K, ? extends V> e : valueMap.entrySet()) {
      put(e.getKey(), e.getValue());
    }
  }

  @Override
  protected <R> EntryAction<K, V, R> createEntryAction(K key, Entry<K, V> e, Semantic<K, V, R> op) {
    return new MyEntryAction<>(op, key, e);
  }

  @Override
  protected <R> MyEntryAction<R> createFireAndForgetAction(Entry<K, V> e, Semantic<K, V, R> op) {
    return new MyEntryAction<>(op, e.getKey(), e, EntryAction.NOOP_CALLBACK);
  }

  @Override
  public Executor getExecutor() {
    return executor;
  }

  class MyEntryAction<R> extends EntryAction<K, V, R> {

    MyEntryAction(Semantic<K, V, R> op, K k, Entry<K, V> e) {
      super(HeapCache.this, HeapCache.this, op, k, e);
    }

    MyEntryAction(Semantic<K, V, R> op, K k,
                         Entry<K, V> e, CompletedCallback cb) {
      super(HeapCache.this, HeapCache.this, op, k, e, cb);
    }

    @Override
    protected Timing<K, V> timing() {
      return timing;
    }

    @Override
    public Executor getLoaderExecutor() {
      return null;
    }

    @Override
    protected Executor executor() { return executor; }

    @Override
    public ExceptionPropagator getExceptionPropagator() {
      return exceptionPropagator;
    }

  }

  /** For assertions and tests */
  public boolean bigLockHold() {
    return Thread.holdsLock(lock);
  }

  /**
   * The stubs of a cold storage are in the hash table, but not in the size. Both counts change
   * in separate lock sections: a drop removes its stubs from the table first and the eviction
   * counts the batch off afterwards, so while it runs the difference may be too low, in a small
   * cache of mostly stubs below 0. Approximate under concurrency anyway, so never below 0.
   */
  public final long getTotalEntryCount() {
    return Math.max(0, hash.getSize() - eviction.getStubCount());
  }

  protected IntegrityState getIntegrityState() {
    assert bigLockHold();
    EvictionMetrics em = eviction.getMetricsLocked();
    long size = hash.getSizeWithGlobalLock() - eviction.getStubCount();
    IntegrityState is = new IntegrityState()
      .checkEquals("hash.getSize() == hash.calcEntryCount()",
        hash.getSizeWithGlobalLock(),
        hash.calcEntryCount());
    if (em.getEvictionRunningCount() > 0) {
      is.check("eviction running: hash.getSize() == eviction.getSize()", true)
        .check("eviction running: newEntryCnt == hash.getSize() + evictedCnt ....", true);
    } else {
      is.checkEquals("hash.getSize() == eviction.getSize()", size, em.getSize())
        .checkEquals("newEntryCnt == hash.getSize() + evictedCnt + expiredRemoveCnt + " +
            "removeCnt + clearedCnt + virginRemovedCnt",
          em.getNewEntryCount(), size + em.getEvictedCount() +
            em.getExpiredRemovedCount() + em.getRemovedCount() + clearRemovedCnt +
            em.getVirginRemovedCount());
    }
    eviction.checkIntegrity(is);
    return is;
  }

  public final void checkIntegrity() {
    checkIntegrity(this);
  }

  /**
   * Check internal data structures and throw and exception if something is wrong, used for unit
   * testing
   */
  final void checkIntegrity(InternalCache userCache) {
    executeWithGlobalLock((Supplier<Void>) () -> {
      IntegrityState is = getIntegrityState();
      throwErrorOnIntegrityFailure(is, this);
      return null;
    });
  }

  static void throwErrorOnIntegrityFailure(IntegrityState is, InternalCache userCache) {
    if (is.isFailure()) {
      throw new Error("cache2k integrity error: " +
        is.getFailingChecks() + ", " + userCache.getInfo());
    }
  }

  @Override
  public final InternalCacheInfo getInfo() {
    return getInfo(this);
  }

  @Override
  public final InternalCacheInfo getConsistentInfo() {
    return getConsistentInfo(this);
  }

  public final InternalCacheInfo getInfo(InternalCache userCache) {
    return generateInfoMaybeLocked(userCache);
  }

  public final InternalCacheInfo getConsistentInfo(InternalCache userCache) {
    return executeWithGlobalLock(() -> generateInfoMaybeLocked(userCache));
  }

  /**
   * Generate info, optionally within the global lock. In cache the global
   * lock is held, an integrity check is performed as well.
   */
  CacheBaseInfo generateInfoMaybeLocked(InternalCache userCache) {
    CacheBaseInfo info = new CacheBaseInfo(HeapCache.this, userCache, clock.ticks());
    return info;
  }

  @Override
  public CommonMetrics getCommonMetrics() {
    return metrics;
  }

  /**
   * Execute job while making sure that no other operations are going on.
   * In case the eviction is connected via a queue we need to stop the queue processing.
   * On the other hand we needs to make sure that the queue is drained because this
   * method is used to access the recent statistics or check integrity. Draining the queue
   * is a two phase job: The draining may not do eviction since we hold the locks, after
   * lifting the lock with do eviction and lock again. This ensures that all
   * queued entries are processed up to the point when the method was called.
   */
  public <T> T executeWithGlobalLock(Supplier<T> job) {
    return executeWithGlobalLock(job, true);
  }

  /**
   * Execute job while making sure that no other operations are going on.
   * In case the eviction is connected via a queue we need to stop the queue processing.
   * On the other hand we needs to make sure that the queue is drained because this
   * method is used to access the recent statistics or check integrity. Draining the queue
   * is a two phase job: The draining may not do eviction since we hold the locks, after
   * lifting the lock with do eviction and lock again. This ensures that all
   * queued entries are processed up to the point when the method was called.
   *
   * @param checkClosed variant, this method is needed once without check during the close itself
   */
  private <T> T executeWithGlobalLock(Supplier<T> job, boolean checkClosed) {
    synchronized (lock) {
      if (checkClosed) { checkClosed(); }
      T result = hash.runTotalLocked(() -> eviction.runLocked(job::get));
      return result;
    }
  }

  @Override
  public final TimeReference getClock() {
    return clock;
  }

  @Override
  public final Eviction getEviction() { return eviction; }

  public final HashTable<K, V> getHashTable() { return hash; }

  public final boolean isKeyObjInEntry() { return keyObjInEntry; }

  public boolean isDisabled() {
    return disabled;
  }

  public void setDisabled(boolean disabled) {
    this.disabled = disabled;
  }

  @Override
  public CacheManager getCacheManager() {
    return manager;
  }

  /**
   * This function calculates a modified hash code. The intention is to
   * "rehash" the incoming integer hash codes to overcome weak hash code
   * implementations. Identical to latest Java VMs.
   *
   * <p>The mapping needs to be unique, so we can skip equals() check for
   * integer key optimizations.
   *
   * @see java.util.HashMap#hash
   * @see java.util.concurrent.ConcurrentHashMap#spread
   */
  @SuppressWarnings("JavadocReference")
  public static int spreadHash(int h) {
    return h ^ h >>> 16;
  }

  /**
   * We store either the spread hash code or the raw int or long key in the hash table.
   * Type checks instead of overriding, so the call stays monomorphic when caches with
   * different key types are used.
   */
  public final long toStoredHashCodeOrKey(K key, int hc) {
    if (keyObjInEntry) {
      return hc;
    }
    if (key instanceof Integer) {
      return ((Integer) key).intValue();
    }
    return ((Long) key).longValue();
  }

  /**
   * The key is stored in the entry or in its hash code field. Overridden for specialised
   * entries, e.g. by key type.
   *
   * @param key {@code null} for int and long keyed caches
   * @param val the stored hash code or key, see {@link #toStoredHashCodeOrKey}
   */
  public Entry<K, V> newEntry(K key, long val) {
    return new ObjKeyEntry<>(key, val);
  }

  public int spreadHashFromEntry(Entry e) {
    return (int) e.hashCode;
  }

  /**
   * Extracts key object from entry. Either returns the stored key object or the integer object
   * created from the hashCode field.
   */
  public K keyObjFromEntry(Entry<K, V> e) { return e.getKeyObj(); }

  /**
   * Adapts a {@link CacheLoader} that implements {@link AutoCloseable}, so it is closed
   * with the cache.
   */
  static final class ClosingLoaderAdapter<K, V> implements AdvancedCacheLoader<K, V>, AutoCloseable {

    private final CacheLoader<K, V> loader;

    ClosingLoaderAdapter(CacheLoader<K, V> loader) {
      this.loader = loader;
    }

    @Override
    public V load(K key, long startTime, @Nullable CacheEntry<K, V> currentEntry)
      throws Exception {
      return loader.load(key);
    }

    @Override
    public void close() throws Exception {
      ((AutoCloseable) loader).close();
    }

  }

  public HashTable<K, V> createHashTable() {
    return new StampedHash<>(this);
  }

}
