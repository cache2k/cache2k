// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.Entry;
import org.cache2k.core.HashTable;
import org.cache2k.core.HeapCache;
import org.cache2k.core.internal.InternalConfig;
import org.cache2k.core.eviction.AbstractEviction;
import org.cache2k.core.eviction.ColdStorage;
import org.cache2k.core.eviction.EntryData;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.eviction.HeapCacheForEviction;
import org.cache2k.api.event.CacheEntryEvictedListener;
import org.cache2k.testing.SimulatedClock;
import org.cache2k.test.util.TestingBase;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cold storage: evicted entries stay as stubs in the hash table, their content in the cold
 * storage of the eviction segment, see {@link ColdStorage} and {@link ColdStorageSupport}, here
 * the test storage {@link MapColdStorage}, which checks the protocol of the addresses.
 * Operations on a key restore the content, iteration and size do not see it, a write that does
 * not read the old content gives it back without restoring it.
 */
public class ColdStorageTest extends TestingBase {

  private static final int CAPACITY = 10;
  private static final int VALUE_OFFSET = 1000;

  private final AtomicInteger loads = new AtomicInteger();

  private Cache2kBuilder<Integer, Integer> softBuilder() {
    return builder()
      .entryCapacity(CAPACITY)
      .loader(key -> {
        loads.incrementAndGet();
        return -key;
      })
      .with(InternalConfig.class, b -> b.coldStorage(MapColdStorage.factory()));
  }

  /**
   * Cache with {@link #CAPACITY} + 1 entries put, so exactly one entry is evicted into the
   * history.
   */
  private Cache<Integer, Integer> cacheWithOneEvicted() {
    Cache<Integer, Integer> c = cache = softBuilder().build();
    putValues(c, 0, CAPACITY + 1);
    return c;
  }

  private static void putValues(Cache<Integer, Integer> c, int from, int to) {
    for (int i = from; i < to; i++) {
      c.put(i, i + VALUE_OFFSET);
    }
  }

  /** Keys of the stubs in the hash table, scanned without resurrecting them */
  @SuppressWarnings({"unchecked", "rawtypes"})
  static <K> List<K> stubKeys(Cache<K, ?> c) {
    HeapCache<K, ?> h = c.requestInterface(HeapCache.class);
    List<K> keys = new ArrayList<>();
    for (Entry e : h.getHashTable().getEntries()) {
      for (; e != null; e = e.another) {
        if (e.isStub()) {
          keys.add((K) e.getKey());
        }
      }
    }
    return keys;
  }

  /** Keys of all entries in the hash table, stubs included */
  @SuppressWarnings({"unchecked", "rawtypes"})
  static <K> List<K> hashKeys(Cache<K, ?> c) {
    HeapCache<K, ?> h = c.requestInterface(HeapCache.class);
    List<K> keys = new ArrayList<>();
    for (Entry e : h.getHashTable().getEntries()) {
      for (; e != null; e = e.another) {
        keys.add((K) e.getKey());
      }
    }
    return keys;
  }

  @SuppressWarnings("unchecked")
  private static <K, V> HashTable<K, V> hash(HeapCache<K, V> h) {
    return h.getHashTable();
  }

  private static <K, V> ColdStorageSupport<K, V> support(HeapCache<K, V> h) {
    return h.getColdStorageSupport();
  }

  private static AbstractEviction segment(HeapCache<?, ?> h, Entry<?, ?> e) {
    return (AbstractEviction) h.getEviction().getSegment(e.intHash());
  }

  /** Act like the garbage collector cleared the content of all segments, see {@link MapColdStorage} */
  private static void clearHistoryReferences(Cache<?, ?> c) {
    for (Eviction ev : ((InternalCache<?, ?>) c).getEviction().getSegments()) {
      AbstractEviction segment = (AbstractEviction) ev;
      ColdStorage<?, ?> storage = segment.getColdStorage();
      if (storage == null) {
        continue;
      }
      segment.lock();
      try {
        storage.dropAll();
      } finally {
        segment.unlock();
      }
    }
  }

  private static int onlyStub(Cache<Integer, Integer> c) {
    List<Integer> stubs = stubKeys(c);
    assertThat(stubs).hasSize(1);
    return stubs.get(0);
  }

  private static int historySize(Cache<?, ?> c) {
    return sumStorages(c, MapColdStorage::size);
  }

  /** Calls of take over all segments */
  private static int takeCount(Cache<?, ?> c) {
    return sumStorages(c, MapColdStorage::getTakeCount);
  }

  /** Calls of release over all segments */
  private static int releaseCount(Cache<?, ?> c) {
    return sumStorages(c, MapColdStorage::getReleaseCount);
  }

  private static int sumStorages(Cache<?, ?> c,
                                 java.util.function.ToIntFunction<MapColdStorage<?, ?>> f) {
    int sum = 0;
    for (Eviction ev : ((InternalCache<?, ?>) c).getEviction().getSegments()) {
      ColdStorage<?, ?> storage = ((AbstractEviction) ev).getColdStorage();
      sum += storage != null ? f.applyAsInt((MapColdStorage<?, ?>) storage) : 0;
    }
    return sum;
  }

  /**
   * The evicted entry stays as stub: not in the size and not in the iteration, but a key
   * operation finds it.
   */
  @Test
  public void evictionKeepsStub() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    assertThat(historySize(c)).isEqualTo(1);
    assertThat(c.asMap().size()).isEqualTo(CAPACITY);
    assertThat(c.keys()).hasSize(CAPACITY).doesNotContain(k);
    assertThat(c.containsKey(k)).isTrue();
    assertThat(c.keys()).contains(k);
    assertThat(c.asMap().size()).isEqualTo(CAPACITY);
    assertThat(c.toString()).contains("coldStorage(map=1");
    checkIntegrity();
  }

  @Test
  public void getResurrectsWithoutLoad() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    Entry<Integer, Integer> stub = hash(h).lookup(null, HeapCache.spreadHash(k), k);
    assertThat(c.get(k)).isEqualTo(k + VALUE_OFFSET);
    assertThat(hash(h).lookup(null, HeapCache.spreadHash(k), k))
      .as("the stub has its data again, no new entry").isSameAs(stub);
    assertThat(loads.get()).isZero();
    assertThat(stubKeys(c)).hasSize(1).doesNotContain(k);
    assertThat(historySize(c)).isEqualTo(1);
    assertThat(c.getEntry(k).getValue()).isEqualTo(k + VALUE_OFFSET);
    checkIntegrity();
  }

  @Test
  public void getEntryResurrects() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    assertThat(c.getEntry(k).getValue()).isEqualTo(k + VALUE_OFFSET);
    assertThat(loads.get()).isZero();
  }

  @Test
  public void peekResurrects() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    assertThat(c.peek(k)).isEqualTo(k + VALUE_OFFSET);
    int k2 = onlyStub(c);
    assertThat(c.peekEntry(k2).getValue()).isEqualTo(k2 + VALUE_OFFSET);
    assertThat(loads.get()).isZero();
  }

  /**
   * A put does not read the old content: the address goes back to the storage, the stub lives
   * on as a new entry with the put value, no restore.
   */
  @Test
  public void putReleases() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    Entry<Integer, Integer> stub = hash(h).lookup(null, HeapCache.spreadHash(k), k);
    c.put(k, 4711);
    assertThat(releaseCount(c)).isEqualTo(1);
    assertThat(takeCount(c)).isZero();
    assertThat(hash(h).lookup(null, HeapCache.spreadHash(k), k))
      .as("the stub lives again, no new entry").isSameAs(stub);
    assertThat(c.peek(k)).isEqualTo(4711);
    assertThat(stubKeys(c)).hasSize(1).doesNotContain(k);
    assertThat(c.asMap().size()).isEqualTo(CAPACITY);
    assertThat(loads.get()).isZero();
    checkIntegrity();
  }

  /** The expiry policy sees no old entry for a put on a stub, the key is absent for it */
  @Test
  public void putOnStubExpiryPolicySeesNoOldEntry() {
    List<Object> oldEntries = new ArrayList<>();
    Cache<Integer, Integer> c = cache = softBuilder()
      .expiryPolicy((key, value, loadTime, oldEntry) -> {
        if (value == 4711) {
          oldEntries.add(oldEntry == null ? "none" : oldEntry.getValue());
        }
        return org.cache2k.api.expiry.ExpiryTimeValues.ETERNAL;
      })
      .build();
    putValues(c, 0, CAPACITY + 1);
    int k = onlyStub(c);
    c.put(k, 4711);
    assertThat(oldEntries).containsExactly("none");
    assertThat(releaseCount(c)).isEqualTo(1);
    assertThat(c.peek(k)).isEqualTo(4711);
    checkIntegrity();
  }

  /** An entry processor that only writes does not restore, one that reads does */
  @Test
  public void invokeWriteOnlyReleases() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    c.invoke(k, e -> e.setValue(4711));
    assertThat(releaseCount(c)).isEqualTo(1);
    assertThat(takeCount(c)).isZero();
    assertThat(c.peek(k)).isEqualTo(4711);
    k = onlyStub(c);
    int key = k;
    Integer v = c.invoke(k, e -> e.getValue());
    assertThat(v).isEqualTo(key + VALUE_OFFSET);
    assertThat(takeCount(c)).isEqualTo(1);
    assertThat(releaseCount(c)).isEqualTo(1);
    assertThat(loads.get()).isZero();
    checkIntegrity();
  }

  @Test
  public void conditionalWritesSeeResurrectedValue() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    assertThat(c.putIfAbsent(k, 4711)).isFalse();
    k = onlyStub(c);
    assertThat(c.peekAndPut(k, 4711)).isEqualTo(k + VALUE_OFFSET);
    k = onlyStub(c);
    assertThat(c.peekAndReplace(k, 4711)).isEqualTo(k + VALUE_OFFSET);
    k = onlyStub(c);
    assertThat(c.replace(k, 4711)).isTrue();
    k = onlyStub(c);
    assertThat(c.replaceIfEquals(k, k + VALUE_OFFSET, 4711)).isTrue();
    k = onlyStub(c);
    assertThat(c.computeIfAbsent(k, key -> 4711)).isEqualTo(k + VALUE_OFFSET);
    k = onlyStub(c);
    Integer invoked = c.invoke(k, e -> e.getValue());
    assertThat(invoked).isEqualTo(k + VALUE_OFFSET);
    assertThat(loads.get()).isZero();
    checkIntegrity();
  }

  @Test
  public void peekAndRemoveReturnsResurrectedValue() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    assertThat(c.peekAndRemove(k)).isEqualTo(k + VALUE_OFFSET);
    assertThat(c.peek(k)).isNull();
    assertThat(stubKeys(c)).hasSize(1).doesNotContain(k);
    assertThat(c.get(k)).isEqualTo(-k);
    assertThat(loads.get()).isEqualTo(1);
    checkIntegrity();
  }

  @Test
  public void remove() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    c.remove(k);
    assertThat(c.peek(k)).isNull();
    checkIntegrity();
  }

  @Test
  public void containsAndRemove() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    assertThat(c.containsAndRemove(k)).isTrue();
    assertThat(c.containsKey(k)).isFalse();
    checkIntegrity();
  }

  @Test
  public void removeIfEquals() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    assertThat(c.removeIfEquals(k, 4711)).isFalse();
    assertThat(c.removeIfEquals(k, k + VALUE_OFFSET)).isTrue();
    assertThat(c.containsKey(k)).isFalse();
    checkIntegrity();
  }

  /** A key in the history needs no load */
  @Test
  public void loadAllResurrects() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    c.loadAll(java.util.Collections.singleton(k)).join();
    assertThat(loads.get()).isZero();
    assertThat(c.peek(k)).isEqualTo(k + VALUE_OFFSET);
  }

  /** A reload restores the stub first, the loader sees the old entry */
  @Test
  public void loadAndReplaceLoads() {
    List<Object> oldValues = new ArrayList<>();
    Cache<Integer, Integer> c = cache = builder()
      .entryCapacity(CAPACITY)
      .loader((key, startTime, currentEntry) -> {
        loads.incrementAndGet();
        oldValues.add(currentEntry == null ? "none" : currentEntry.getValue());
        return -key;
      })
      .with(InternalConfig.class, b -> b.coldStorage(MapColdStorage.factory()))
      .build();
    putValues(c, 0, CAPACITY + 1);
    int k = onlyStub(c);
    c.reloadAll(java.util.Collections.singleton(k)).join();
    assertThat(c.peek(k)).isEqualTo(-k);
    assertThat(loads.get()).isEqualTo(1);
    assertThat(takeCount(c)).isEqualTo(1);
    assertThat(oldValues).containsExactly(k + VALUE_OFFSET);
    checkIntegrity();
  }

  /**
   * A limit of 0 entries keeps no copies: an evicted key is absent, like without history, e.g.
   * {@code containsKey}; the stubs are dropped when found or by a later eviction.
   */
  @Test
  public void tinyCapacity() {
    Cache<Integer, Integer> c = cache = softBuilder().entryCapacity(2)
      .with(InternalConfig.class, b -> b.coldStorage(MapColdStorage.factory(true)))
      .build();
    putValues(c, 0, 20);
    assertThat(historySize(c)).isZero();
    assertThat(stubKeys(c).size()).isLessThanOrEqualTo(1);
    for (int k : stubKeys(c)) {
      assertThat(c.containsKey(k)).isFalse();
    }
    assertThat(stubKeys(c)).isEmpty();
    checkIntegrity();
  }

  /**
   * A history cleared by the garbage collector: the copies are gone, stubs are dropped
   * when found and at the next eviction.
   */
  @Test
  public void clearedReferenceDropsStubs() {
    Cache<Integer, Integer> c = cache = softBuilder().build();
    putValues(c, 0, CAPACITY + 3);
    List<Integer> stubs = stubKeys(c);
    assertThat(stubs).hasSize(3);
    clearHistoryReferences(c);
    assertThat(c.peek(stubs.get(0))).isNull();
    putValues(c, 100, 104);
    Set<Integer> remaining = new HashSet<>(stubKeys(c));
    assertThat(remaining).doesNotContainAnyElementsOf(stubs);
    assertThat(historySize(c)).isEqualTo(4);
    assertThat(remaining).hasSize(4);
    assertThat(c.get(stubs.get(1))).isEqualTo(-stubs.get(1));
    assertThat(loads.get()).isEqualTo(1);
    checkIntegrity();
  }

  /**
   * The content of all keys went away and no key is accessed: the drop queue tells which stubs
   * to drop, the evictions drop them, a chunk of the eviction per eviction, without a scan of the
   * hash table.
   */
  @Test
  public void clearedChunksDropStubsPaced() {
    Cache<Integer, Integer> c = cache = softBuilder().entryCapacity(100).build();
    putValues(c, 0, 130);
    List<Integer> before = stubKeys(c);
    assertThat(before).hasSize(30);
    clearHistoryReferences(c);
    putValues(c, 1000, 1001);
    assertThat(stubKeys(c).size()).isBetween(2, 30);
    putValues(c, 1001, 1040);
    assertThat(stubKeys(c)).doesNotContainAnyElementsOf(before);
    assertThat(historySize(c)).isEqualTo(40);
    checkIntegrity();
  }

  @Test
  public void clearDropsAll() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    c.clear();
    assertThat(stubKeys(c)).isEmpty();
    assertThat(historySize(c)).isZero();
    assertThat(c.peek(k)).isNull();
    checkIntegrity();
  }

  /**
   * A thread that found the stub before the clear restores it: it is not in the hash table any
   * more, the clear freed its address, it becomes gone without asking the storage.
   */
  @Test
  public void stubAfterClear() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    int k = onlyStub(c);
    Entry<Integer, Integer> stub = (Entry<Integer, Integer>) hash(h).lookup(null, HeapCache.spreadHash(k), k);
    c.clear();
    assertThat(support(h).resurrect(stub, null, HeapCache.spreadHash(k), k)).isNull();
    synchronized (stub) {
      assertThat(stub.isGone()).isTrue();
      assertThat(stub.isEvicted()).isTrue();
      assertThat(stub.toString()).contains("gone");
    }
    assertThat(stub.isStub()).as("dropped stub").isFalse();
    assertThat(stub.getRawValueOrWrapper()).isNull();
    assertThat(support(h).resurrect(stub, null, HeapCache.spreadHash(k), k)).isNull();
    assertThat(c.asMap().size()).isZero();
    checkIntegrity();
  }

  /**
   * A clear between the lookup that confirms the stub and the eviction lock: the clear count
   * under the lock differs, the storage is not asked, its address may be free. Simulated with a
   * count from before, the restore and the write, see the design note cold storage and clear.
   */
  @Test
  public void clearBeforeEvictionLock() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    int k = onlyStub(c);
    Entry<Integer, Integer> stub = hash(h).lookup(null, HeapCache.spreadHash(k), k);
    int stale = h.getClearOrCloseCount() - 1;
    synchronized (stub) {
      assertThat(h.getEviction().restoreFromColdStorage(stub, null, stale))
        .isEqualTo(ColdStorage.GONE);
      assertThat(h.getEviction().releaseStub(stub, stale)).isFalse();
      assertThat(stub.isStub()).isTrue();
    }
    assertThat(takeCount(c)).isZero();
    assertThat(releaseCount(c)).isZero();
    assertThat(h.getEviction().getStubCount()).as("not counted off").isEqualTo(1);
    assertThat(c.get(k)).isEqualTo(k + VALUE_OFFSET);
    checkIntegrity();
  }

  /**
   * The eviction to a stub of an entry that a clear removed from the replacement list after the
   * eviction chose it: not added to the storage, not counted, gone.
   */
  @Test
  public void clearBeforeEvictionToStub() {
    Cache<Integer, Integer> c = cache = softBuilder().build();
    putValues(c, 0, 1);
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    Entry<Integer, Integer> e = hash(h).lookup(null, HeapCache.spreadHash(0), 0);
    AbstractEviction segment = segment(h, e);
    c.clear();
    synchronized (e) {
      assertThat(e.isRemovedFromReplacementList()).isTrue();
      assertThat(segment.addToColdStorage(e)).isEqualTo(AbstractEviction.CLEARED);
    }
    assertThat(historySize(c)).isZero();
    assertThat(h.getEviction().getStubCount()).isZero();
    checkIntegrity();
  }

  /**
   * An operation locks an entry that became a stub after its lookup: it looks up again; the put
   * does not read the old content, the stub gives its address back and the put writes into it.
   */
  @Test
  public void putOnEntryThatBecameStub() throws Exception {
    Cache<Integer, Integer> c = cache = softBuilder().build();
    putValues(c, 0, CAPACITY);
    int k = 3;
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    evictWhileOperationWaits(h, k, () -> c.put(k, 4711));
    assertThat(releaseCount(c)).as("the put releases, no restore").isEqualTo(1);
    assertThat(takeCount(c)).isZero();
    assertThat(stubKeys(c)).isEmpty();
    assertThat(historySize(c)).isZero();
    assertThat(c.peek(k)).isEqualTo(4711);
    assertThat(c.keys()).contains(k);
    assertThat(c.asMap().size()).isEqualTo(CAPACITY);
    checkIntegrity();
  }

  /** As {@link #putOnEntryThatBecameStub()}, the remove removes the restored entry */
  @Test
  public void removeOnEntryThatBecameStub() throws Exception {
    Cache<Integer, Integer> c = cache = softBuilder().build();
    putValues(c, 0, CAPACITY);
    int k = 3;
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    evictWhileOperationWaits(h, k, () -> c.remove(k));
    assertThat(stubKeys(c)).isEmpty();
    assertThat(historySize(c)).isZero();
    assertThat(c.peek(k)).isNull();
    assertThat(c.asMap().size()).isEqualTo(CAPACITY - 1);
    checkIntegrity();
  }

  /**
   * Hold the lock of the entry of the key until the operation in another thread waits for it,
   * then evict the entry into the history, like the eviction does with the entry lock held.
   */
  private static void evictWhileOperationWaits(HeapCache<Integer, Integer> h, int k,
                                               Runnable operation) throws Exception {
    Entry<Integer, Integer> e = hash(h).lookup(null, HeapCache.spreadHash(k), k);
    Thread thread = new Thread(operation);
    synchronized (e) {
      thread.start();
      org.cache2k.pinpoint.Await.waitFor("operation waits for the entry lock", () -> {
        assertThat(thread.isAlive()).isTrue();
        return thread.getState() == Thread.State.BLOCKED;
      });
      support(h).evictToColdStorage(e, segment(h, e));
      assertThat(((Entry<Integer, Integer>) e).isStub()).isTrue();
    }
    org.cache2k.pinpoint.Await.joinThread(thread);
  }

  /** The eviction of an entry that a clear removed already */
  @Test
  public void evictAfterClear() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    int k = c.keys().iterator().next();
    Entry<Integer, Integer> e = (Entry<Integer, Integer>) hash(h).lookup(null, HeapCache.spreadHash(k), k);
    c.clear();
    synchronized (e) {
      support(h).evictToColdStorage(e, segment(h, e));
      assertThat(e.isGone()).isTrue();
    }
    assertThat(stubKeys(c)).isEmpty();
    checkIntegrity();
  }

  /**
   * Keys with the same hash code are in one collision chain, the stub is not the first.
   * The evicted entry is the oldest, the chain starts with the newest.
   */
  @Test
  public void collision() {
    assertThat("Aa".hashCode()).isEqualTo("BB".hashCode());
    Cache<String, String> c = cache = builder(String.class, String.class)
      .entryCapacity(CAPACITY)
      .with(InternalConfig.class, b -> b.coldStorage(MapColdStorage.factory()))
      .build();
    c.put("Aa", "1");
    c.put("BB", "2");
    for (int i = 2; i <= CAPACITY; i++) {
      c.put("k" + i, "v" + i);
    }
    assertThat(stubKeys(c)).containsExactly("Aa");
    assertThat(c.peek("Aa")).isEqualTo("1");
    assertThat(c.peek("BB")).isEqualTo("2");
    checkIntegrity();
  }

  /**
   * Resurrected stubs stay in the ring of the history until dropped, the ring is limited
   * to twice the size of the history.
   */
  @Test
  public void repeatedResurrection() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    for (int i = 0; i < 20; i++) {
      int k = onlyStub(c);
      assertThat(c.peek(k)).isEqualTo(k + VALUE_OFFSET);
    }
    assertThat(historySize(c)).isEqualTo(1);
    assertThat(loads.get()).isZero();
    checkIntegrity();
  }

  /**
   * A reader without lock found the stub, another thread restored it before the reader saw no
   * value: the reader finds the same entry with its data, no miss. The stub never leaves the
   * hash table, no entry object is created.
   */
  @Test
  public void readerFindsResurrectedEntry() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    int k = onlyStub(c);
    Entry<Integer, Integer> stub = (Entry<Integer, Integer>) hash(h).lookup(null, HeapCache.spreadHash(k), k);
    assertThat(c.peek(k)).isEqualTo(k + VALUE_OFFSET);
    Entry<Integer, Integer> current = h.restoreForReader(stub, k);
    assertThat(current).isSameAs(stub);
    assertThat(current.getValue()).isEqualTo(k + VALUE_OFFSET);
    assertThat(loads.get()).isZero();
  }

  /** Readers on a stub whose copy is gone report a miss */
  @Test
  public void readersOnStubWithoutCopy() {
    Cache<Integer, Integer> c = cache = softBuilder().build();
    putValues(c, 0, CAPACITY + 4);
    List<Integer> stubs = stubKeys(c);
    assertThat(stubs).hasSize(4);
    clearHistoryReferences(c);
    assertThat(c.peek(stubs.get(0))).isNull();
    assertThat(c.peekEntry(stubs.get(1))).isNull();
    assertThat(c.containsKey(stubs.get(2))).isFalse();
    boolean exists = c.invoke(stubs.get(3), e -> e.exists());
    assertThat(exists).isFalse();
    assertThat(loads.get()).isZero();
    checkIntegrity();
  }

  @Test
  public void invokeMutatesResurrected() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    Integer v = c.invoke(k, e -> {
      e.setValue(e.getValue() + 1);
      return e.getValue();
    });
    assertThat(v).isEqualTo(k + VALUE_OFFSET);
    assertThat(c.peek(k)).isEqualTo(k + VALUE_OFFSET + 1);
    assertThat(loads.get()).isZero();
    checkIntegrity();
  }

  /** Before the first eviction there is no history */
  @Test
  public void emptyHistory() {
    Cache<Integer, Integer> c = cache = softBuilder().build();
    clearHistoryReferences(c);
    assertThat(historySize(c)).isZero();
    putValues(c, 0, CAPACITY + 1);
    assertThat(historySize(c)).isEqualTo(1);
  }

  @Test
  public void removeAllDropsAll() {
    Cache<Integer, Integer> c = cache = softBuilder().entryCapacity(100).build();
    putValues(c, 0, 200);
    List<Integer> stubs = stubKeys(c);
    assertThat(stubs).isNotEmpty();
    c.removeAll();
    for (int k : stubs) {
      assertThat(c.peek(k)).isNull();
    }
    assertThat(stubKeys(c)).isEmpty();
    assertThat(c.asMap().size()).isZero();
    checkIntegrity();
  }

  @Test
  public void stringKeys() {
    Cache<String, String> c = cache = builder(String.class, String.class)
      .entryCapacity(CAPACITY)
      .with(InternalConfig.class, b -> b.coldStorage(MapColdStorage.factory()))
      .build();
    for (int i = 0; i <= CAPACITY; i++) {
      c.put("k" + i, "v" + i);
    }
    List<String> stubs = stubKeys(c);
    assertThat(stubs).hasSize(1);
    String k = stubs.get(0);
    assertThat(c.peek(k)).isEqualTo("v" + k.substring(1));
    clearHistoryReferences(c);
    List<String> lost = stubKeys(c);
    for (int i = 100; i < 130; i++) {
      c.put("k" + i, "v" + i);
    }
    assertThat(stubKeys(c)).doesNotContainAnyElementsOf(lost);
    assertThat(historySize(c)).isEqualTo(stubKeys(c).size());
    checkIntegrity();
  }

  /** The idle scan wraps the eviction, the history works through it */
  @Test
  public void withIdleScan() {
    Cache<Integer, Integer> c = cache = softBuilder()
      .idleScanTime(1, TimeUnit.HOURS)
      .build();
    putValues(c, 0, CAPACITY + 3);
    List<Integer> stubs = stubKeys(c);
    assertThat(stubs).hasSize(3);
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    int k = stubs.get(1);
    Entry<Integer, Integer> stub = hash(h).lookup(null, HeapCache.spreadHash(k), k);
    int address;
    synchronized (stub) {
      address = stub.getStubAddress();
    }
    assertThat(support(h).dropStubOf(null, k)).isEqualTo(address);
    assertThat(support(h).dropStubOf(null, k)).as("no stub any more")
      .isEqualTo(HeapCacheForEviction.NO_STUB);
    assertThat(stubKeys(c)).doesNotContain(k);
    c.clear();
    putValues(c, 0, CAPACITY + 3);
    stubs = stubKeys(c);
    assertThat(stubs).hasSize(3);
    clearHistoryReferences(c);
    c.removeAll();
    putValues(c, 100, 100 + CAPACITY);
    assertThat(stubKeys(c)).doesNotContainAnyElementsOf(stubs);
    checkIntegrity();
  }

  @Test
  public void stubToString() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    Entry<Integer, Integer> stub = (Entry<Integer, Integer>) hash(c.requestInterface(HeapCache.class)).lookup(null, HeapCache.spreadHash(k), k);
    synchronized (stub) {
      assertThat(stub.isStub()).isTrue();
      assertThat(stub.isGone()).as("a stub is in the hash table").isFalse();
    }
    assertThat(stub.isStub()).isTrue();
    assertThat(stub.isVirgin()).isFalse();
    assertThat(stub.isDataAvailable()).isFalse();
    assertThat(stub.hasFreshData(c.requestInterface(HeapCache.class).getClock())).isFalse();
    assertThat(stub.getValueOrException()).isNull();
  }

  /** Several eviction segments, the stub is resurrected from its segment */
  @Test
  public void segmented() {
    Cache<Integer, Integer> c = cache = softBuilder()
      .entryCapacity(2000)
      .with(InternalConfig.class, b -> b.evictionSegmentCount(2))
      .build();
    putValues(c, 0, 2100);
    List<Integer> stubs = stubKeys(c);
    assertThat(stubs).isNotEmpty();
    int found = 0;
    for (int k : stubs) {
      Integer v = c.peek(k);
      if (v != null) {
        assertThat(v).isEqualTo(k + VALUE_OFFSET);
        found++;
      }
    }
    assertThat(found).isGreaterThan(0);
    checkIntegrity();
    clearHistoryReferences(c);
    c.removeAll();
    putValues(c, 5000, 7100);
    for (int k : stubKeys(c)) {
      if (k < 5000) {
        assertThat(c.peek(k)).isNull();
      }
    }
    assertThat(stubKeys(c)).allMatch(k -> k >= 5000);
    checkIntegrity();
  }

  /** An eviction listener would see the entry evicted, so no history */
  @Test
  public void noHistoryWithEvictionListener() {
    Cache<Integer, Integer> c = cache = softBuilder()
      .addListener((CacheEntryEvictedListener<Integer, Integer>) (cc, entry) -> { })
      .build();
    putValues(c, 0, CAPACITY * 3);
    assertThat(c.toString()).doesNotContain("softHistory(");
    clearHistoryReferences(c);
    assertThat(historySize(c)).isZero();
  }

  /** Refresh ahead state is not kept in the copy, so no history */
  @Test
  public void noHistoryWithRefreshAhead() {
    Cache<Integer, Integer> c = cache = softBuilder()
      .expireAfterWrite(5, TimeUnit.MINUTES)
      .refreshAhead(true)
      .build();
    putValues(c, 0, CAPACITY * 3);
    assertThat(stubKeys(c)).isEmpty();
  }

  /** Expired entries kept with {@code keepDataAfterExpired} are evicted without history */
  @Test
  public void noHistoryForExpiredData() throws Exception {
    SimulatedClock clock = new SimulatedClock(true, 1000);
    Cache<Integer, Integer> c = cache = softBuilder()
      .timeReference(clock)
      .scheduler(clock)
      .timerLag(0, TimeUnit.MILLISECONDS)
      .expireAfterWrite(1, TimeUnit.SECONDS)
      .keepDataAfterExpired(true)
      .build();
    putValues(c, 0, CAPACITY);
    clock.sleep(2_000);
    putValues(c, 100, 100 + CAPACITY * 3);
    assertThat(hashKeys(c).stream().filter(k -> k < 100).count())
      .as("an expired entry was evicted").isLessThan(CAPACITY);
    assertThat(stubKeys(c)).isNotEmpty().allMatch(k -> k >= 100);
    int expired = hashKeys(c).stream().filter(k -> k < 100).findFirst().get();
    assertThat(c.peek(expired)).isNull();
    assertThat(c.containsKey(expired)).isFalse();
    assertThat(c.peekEntry(expired)).isNull();
    checkIntegrity();
  }

  /** Recorded modification times are not kept in the copy, so no history */
  @Test
  public void noHistoryWithModificationTime() {
    Cache<Integer, Integer> c = cache = softBuilder().recordModificationTime(true).build();
    putValues(c, 0, CAPACITY * 3);
    assertThat(stubKeys(c)).isEmpty();
  }

  /**
   * The expiry state travels with the copy: resurrected, the entry expires at its original
   * time; expired in the history, it is not resurrected.
   */
  @Test
  public void expiryTravelsWithCopy() throws Exception {
    expiryTravelsWithCopy(false);
  }

  @Test
  public void sharpExpiryTravelsWithCopy() throws Exception {
    expiryTravelsWithCopy(true);
  }

  private void expiryTravelsWithCopy(boolean sharp) throws Exception {
    SimulatedClock clock = new SimulatedClock(true, 1000);
    Cache<Integer, Integer> c = cache = softBuilder()
      .timeReference(clock)
      .scheduler(clock)
      .timerLag(0, TimeUnit.MILLISECONDS)
      .sharpExpiry(sharp)
      .expireAfterWrite(100, TimeUnit.SECONDS)
      .build();
    putValues(c, 0, CAPACITY + 2);
    List<Integer> stubs = stubKeys(c);
    assertThat(stubs).hasSize(2);
    clock.sleep(50_000);
    int k = stubs.get(0);
    assertThat(c.peek(k)).isEqualTo(k + VALUE_OFFSET);
    clock.sleep(51_000);
    assertThat(c.peek(k)).isNull();
    assertThat(c.peek(stubs.get(1))).isNull();
    assertThat(loads.get()).isZero();
    checkIntegrity();
  }

  /**
   * The eviction segment splits while it has stubs: the content of the keys of the new segment
   * goes with them, with their addresses, every stub is restored from the storage of its segment.
   * Also the drop queue entries move: content lost before the split, its stubs dropped after.
   */
  @Test
  public void splitMovesContentAndDrops() {
    int capacity = 1000;
    Cache<Integer, Integer> c = cache = builder()
      .entryCapacity(capacity)
      .with(InternalConfig.class, b -> b.coldStorage(MapColdStorage.factory()))
      .build();
    HeapCache<Integer, Integer> h = c.requestInterface(HeapCache.class);
    assertThat(h.getEviction()).isInstanceOf(SegmentedEviction.class);
    SegmentedEviction eviction = (SegmentedEviction) h.getEviction();
    putValues(c, 0, capacity + 200);
    List<Integer> stubs = stubKeys(c);
    assertThat(stubs).hasSize(200);
    eviction.splitForTesting(0);
    assertThat(eviction.getSegments()).hasSize(2);
    int inNew = 0;
    for (Eviction ev : eviction.getSegments()) {
      ColdStorage<?, ?> storage = ((AbstractEviction) ev).getColdStorage();
      assertThat(storage).as("each segment has its storage").isNotNull();
      inNew += ((MapColdStorage<?, ?>) storage).size();
    }
    assertThat(inNew).as("no content lost").isEqualTo(200);
    checkIntegrity();
    for (int k : stubs.subList(0, 100)) {
      assertThat(c.peek(k)).isEqualTo(k + VALUE_OFFSET);
    }
    clearHistoryReferences(c);
    eviction.splitForTesting(1);
    putValues(c, 10_000, 10_000 + 400);
    assertThat(stubKeys(c)).doesNotContainAnyElementsOf(stubs.subList(100, 200));
    assertThat(loads.get()).isZero();
    checkIntegrity();
  }

  /** Split then merge keeps every content at its address, also the drop queue */
  @Test
  public void mapColdStorageSplitAndMerge() {
    ColdStorage.Factory factory = MapColdStorage.factory();
    MapColdStorage<Integer, Integer> storage =
      (MapColdStorage<Integer, Integer>) factory.<Integer, Integer>create(100);
    List<Integer> addresses = new ArrayList<>();
    for (int k = 0; k < 20; k++) {
      Entry<Integer, Integer> e = new ObjKeyEntry<>(k, k);
      synchronized (e) {
        e.setValueAndRawExpiry(k + VALUE_OFFSET, Entry.DATA_VALID);
      }
      addresses.add(storage.add(e, 100));
    }
    storage.dropAll();
    Entry<Integer, Integer> late = new ObjKeyEntry<>(99, 99);
    synchronized (late) {
      late.setValueAndRawExpiry(99, Entry.DATA_VALID);
    }
    int lateAddress = storage.add(late, 100);
    MapColdStorage<Integer, Integer> target =
      (MapColdStorage<Integer, Integer>) storage.split(hc -> (hc & 1) != 0, 50);
    assertThat(storage.getAddressCount() + target.getAddressCount()).isEqualTo(21);
    assertThat(target.size()).as("the late key is odd").isEqualTo(1);
    storage.merge(target, 100);
    assertThat(target.getAddressCount()).isZero();
    assertThat(storage.getAddressCount()).isEqualTo(21);
    ColdStorage.Drops<Integer> drops = storage.takeDrops(100);
    assertThat(drops.size()).isEqualTo(20);
    for (int i = 0; i < drops.size(); i++) {
      int k = drops.getKeyObj(i);
      assertThat(drops.getStoredHashCode(i)).isEqualTo(k);
      storage.release(k, k, addresses.get(k));
    }
    AtomicInteger restored = new AtomicInteger();
    synchronized (late) {
      assertThat(storage.take(late, lateAddress, new ColdStorage.Restore<Integer, Integer>() {
        @Override
        public void restore(EntryData<Integer, Integer> stub, EntryData<Integer, Integer> slot) {
          assertThat(slot.getRawValueOrWrapper()).isEqualTo(99);
          restored.incrementAndGet();
        }

        @Override
        public void restore(EntryData<Integer, Integer> stub, Object rawValueOrWrapper,
                            long rawExpiry, int hotAndWeight) {
          throw new AssertionError("slots");
        }
      })).isNotEqualTo(ColdStorage.GONE);
    }
    assertThat(restored.get()).isEqualTo(1);
    assertThat(storage.getAddressCount()).isZero();
  }

  /**
   * The strict checks of the test storage: each address is given back once, by take or release,
   * with the key of its content; a drop entry outlives the address of its key.
   */
  @Test
  public void mapColdStorageGivesBackOnce() {
    MapColdStorage<Integer, Integer> storage =
      (MapColdStorage<Integer, Integer>) MapColdStorage.factory().<Integer, Integer>create(100);
    Entry<Integer, Integer> e = new ObjKeyEntry<>(7, 7);
    synchronized (e) {
      e.setValueAndRawExpiry(7 + VALUE_OFFSET, Entry.DATA_VALID);
    }
    int address = storage.add(e, 100);
    storage.dropAll();
    synchronized (e) {
      assertThat(storage.take(e, address, null)).as("content lost").isEqualTo(ColdStorage.GONE);
    }
    assertThat(storage.getAddressCount()).as("free at once").isZero();
    ColdStorage.Drops<Integer> drops = storage.takeDrops(10);
    assertThat(drops.getKeyObj(0)).as("the drop entry is still there").isEqualTo(7);
    org.assertj.core.api.Assertions.assertThatThrownBy(
      () -> storage.release(7, 7, address)).isInstanceOf(AssertionError.class);
    int second = storage.add(e, 100);
    org.assertj.core.api.Assertions.assertThatThrownBy(
      () -> storage.release(8, 8, second)).isInstanceOf(AssertionError.class);
    storage.release(7, 7, second);
    assertThat(storage.getAddressCount()).isZero();
    assertThat(storage.getReleaseCount()).isEqualTo(1);
  }

  /**
   * A drop entry whose stub was restored meanwhile is not answered: the take gave the address
   * back, a release would fail the test storage.
   */
  @Test
  public void dropEntryOfRestoredStubNotReleased() {
    Cache<Integer, Integer> c = cacheWithOneEvicted();
    int k = onlyStub(c);
    clearHistoryReferences(c);
    assertThat(c.get(k)).isEqualTo(-k);
    assertThat(takeCount(c)).isEqualTo(1);
    putValues(c, 100, 100 + CAPACITY);
    assertThat(releaseCount(c)).isZero();
    checkIntegrity();
  }

  @Test
  public void longKeys() {
    Cache<Long, Long> c = cache = builder(Long.class, Long.class)
      .entryCapacity(CAPACITY)
      .with(InternalConfig.class, b -> b.coldStorage(MapColdStorage.factory()))
      .build();
    for (long i = 0; i <= CAPACITY; i++) {
      c.put(i, i + VALUE_OFFSET);
    }
    List<Long> stubs = stubKeys(c);
    assertThat(stubs).hasSize(1);
    long k = stubs.get(0);
    assertThat(c.containsKey(k)).isTrue();
    assertThat(c.peek(k)).isEqualTo(k + VALUE_OFFSET);
    checkIntegrity();
  }

}
