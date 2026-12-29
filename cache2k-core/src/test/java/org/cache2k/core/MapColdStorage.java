// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.eviction.ColdStorage;
import org.cache2k.core.eviction.EntryData;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongPredicate;

/**
 * A cold storage for tests: the content in a {@link HashMap} by address, kept strongly, no limit.
 * It checks the protocol strictly, see {@link ColdStorage}, a violation fails with an
 * {@link AssertionError}: a take or release of an address it did not hand out, or that was given
 * back already, so each address is given back once; content of another key at the address; a
 * call while another one runs, since the cache calls a storage only with the lock of its segment
 * held. Content goes away only by {@link #dropAll()}, like the garbage collector clearing a
 * history, or at once, see {@link #factory(boolean)}.
 *
 * @author Jens Wilke
 */
public final class MapColdStorage<K, V> implements ColdStorage<K, V> {

  /** The storages of the segments of one cache share the addresses */
  public static ColdStorage.Factory factory() {
    return factory(false);
  }

  /**
   * @param dropAtOnce keep no content, every address goes into the drop queue at once, like a
   *                   history of a tiny cache
   */
  public static ColdStorage.Factory factory(boolean dropAtOnce) {
    AtomicInteger addresses = new AtomicInteger(1);
    return new ColdStorage.Factory() {
      @Override
      public <K, V> ColdStorage<K, V> create(long maxSize) {
        return new MapColdStorage<>(dropAtOnce, addresses);
      }
    };
  }

  /**
   * The content at an address that a stub holds, the value {@code null} if the content was lost,
   * then a drop entry is queued
   */
  private static final class Record<K, V> implements EntryData<K, V> {
    final @Nullable K key;
    final long hashCode;
    @Nullable Object valueOrWrapper;
    final long rawExpiry;
    final int hotAndWeight;

    Record(EntryData<K, V> e) {
      key = e.getKeyObj();
      hashCode = e.getStoredHashCode();
      valueOrWrapper = e.getRawValueOrWrapper();
      rawExpiry = e.getRawExpiry();
      hotAndWeight = e.getHotAndWeight();
    }

    @Override
    public @Nullable K getKeyObj() { return key; }

    @Override
    public long getStoredHashCode() { return hashCode; }

    @Override
    public Object getRawValueOrWrapper() {
      return Objects.requireNonNull(valueOrWrapper, "content lost");
    }

    @Override
    public long getRawExpiry() { return rawExpiry; }

    @Override
    public int getHotAndWeight() { return hotAndWeight; }
  }

  private final AtomicInteger addresses;
  private final boolean tiny;
  private final Map<Integer, Record<K, V>> records = new HashMap<>();
  /** Key and hash code of a lost content, see {@link #takeDrops} */
  private static final class Drop<K> {
    final @Nullable K key;
    final long hashCode;

    Drop(Record<K, ?> r) {
      key = r.key;
      hashCode = r.hashCode;
    }
  }

  /** Entries for keys whose stubs may be gone meanwhile, see {@link ColdStorage} */
  private final ArrayDeque<Drop<K>> drops = new ArrayDeque<>();
  /** The thread in a call, see {@link #enter()} */
  private final AtomicReference<@Nullable Thread> inCall = new AtomicReference<>();
  private int takeCount;
  private int releaseCount;

  private MapColdStorage(boolean dropAtOnce, AtomicInteger addresses) {
    this.addresses = addresses;
    tiny = dropAtOnce;
  }

  /**
   * Start of a call: fails if another call runs, which means the caller does not hold the lock
   * of the segment. Catches an overlap only when it happens, not every missing lock.
   */
  private void enter() {
    Thread current = Thread.currentThread();
    if (!inCall.compareAndSet(null, current)) {
      throw new AssertionError("concurrent call, in " + inCall.get() + ", by " + current);
    }
  }

  private void exit() {
    inCall.set(null);
  }

  @Override
  public int add(EntryData<K, V> e, long maxSize) {
    enter();
    try {
      int address = addresses.getAndIncrement();
      Record<K, V> r = new Record<>(e);
      if (r.valueOrWrapper == null) {
        throw new AssertionError("add without data");
      }
      records.put(address, r);
      if (tiny) {
        r.valueOrWrapper = null;
        drops.add(new Drop<>(r));
      }
      return address;
    } finally {
      exit();
    }
  }

  @Override
  public long take(EntryData<K, V> stub, int address, Restore<K, V> restore) {
    enter();
    try {
      Record<K, V> r = giveBack(stub.getKeyObj(), stub.getStoredHashCode(), address, "take");
      takeCount++;
      if (r.valueOrWrapper == null) {
        return GONE;
      }
      restore.restore(stub, r);
      r.valueOrWrapper = null;
      return r.rawExpiry;
    } finally {
      exit();
    }
  }

  /** The address is free at once; it must be held by a stub, i.e. not given back already */
  private Record<K, V> giveBack(@Nullable K key, long hashCode, int address, String op) {
    Record<K, V> r = records.get(address);
    if (r == null) {
      throw new AssertionError(op + " of an address not handed out or given back: " + address);
    }
    if (r.hashCode != hashCode || !Objects.equals(r.key, key)) {
      throw new AssertionError(op + " of another key at address " + address);
    }
    records.remove(address);
    return r;
  }

  @Override
  public @Nullable Drops<K> takeDrops(int max) {
    enter();
    try {
      int n = Math.min(max, drops.size());
      if (n == 0) {
        return null;
      }
      List<Drop<K>> taken = new ArrayList<>(n);
      for (int i = 0; i < n; i++) {
        taken.add(drops.removeFirst());
      }
      return new Drops<K>() {
        @Override public int size() { return n; }
        @Override public @Nullable K getKeyObj(int i) { return taken.get(i).key; }
        @Override public long getStoredHashCode(int i) { return taken.get(i).hashCode; }
      };
    } finally {
      exit();
    }
  }

  @Override
  public void release(@Nullable K key, long storedHashCode, int address) {
    enter();
    try {
      giveBack(key, storedHashCode, address, "release");
      releaseCount++;
    } finally {
      exit();
    }
  }

  /**
   * All content goes away, its addresses go into the drop queue. Also used by tests like the
   * garbage collector clearing a history, with the lock of the segment held.
   */
  @Override
  public void dropAll() {
    enter();
    try {
      for (Map.Entry<Integer, Record<K, V>> e : records.entrySet()) {
        Record<K, V> r = e.getValue();
        if (r.valueOrWrapper != null) {
          r.valueOrWrapper = null;
          drops.add(new Drop<>(r));
        }
      }
    } finally {
      exit();
    }
  }

  @Override
  public void clear() {
    enter();
    try {
      records.clear();
      drops.clear();
    } finally {
      exit();
    }
  }

  @Override
  public String describe() {
    enter();
    try {
      return "map=" + countContent() + ", toDrop=" + drops.size();
    } finally {
      exit();
    }
  }

  @Override
  public ColdStorage<K, V> split(LongPredicate movesToNew, long maxSizeOfNew) {
    enter();
    try {
      MapColdStorage<K, V> target = new MapColdStorage<>(tiny, addresses);
      for (Iterator<Map.Entry<Integer, Record<K, V>>> it = records.entrySet().iterator();
           it.hasNext(); ) {
        Map.Entry<Integer, Record<K, V>> e = it.next();
        if (movesToNew.test(e.getValue().hashCode)) {
          target.records.put(e.getKey(), e.getValue());
          it.remove();
        }
      }
      for (Iterator<Drop<K>> it = drops.iterator(); it.hasNext(); ) {
        Drop<K> d = it.next();
        if (movesToNew.test(d.hashCode)) {
          target.drops.add(d);
          it.remove();
        }
      }
      return target;
    } finally {
      exit();
    }
  }

  @Override
  public void merge(ColdStorage<K, V> storage, long maxSize) {
    MapColdStorage<K, V> other = (MapColdStorage<K, V>) storage;
    enter();
    other.enter();
    try {
      records.putAll(other.records);
      drops.addAll(other.drops);
      other.records.clear();
      other.drops.clear();
    } finally {
      other.exit();
      exit();
    }
  }

  /**
   * Number of keys with content. For a test with no cache operation running, or with the lock of
   * the segment held.
   */
  public int size() {
    enter();
    try {
      return countContent();
    } finally {
      exit();
    }
  }

  private int countContent() {
    int n = 0;
    for (Record<K, V> r : records.values()) {
      if (r.valueOrWrapper != null) {
        n++;
      }
    }
    return n;
  }

  /** Addresses handed out and not given back, with content or lost; see {@link #size()} */
  public int getAddressCount() {
    enter();
    try {
      return records.size();
    } finally {
      exit();
    }
  }

  /** Calls of {@link #take}, for tests, see {@link #size()} */
  public int getTakeCount() {
    enter();
    try {
      return takeCount;
    } finally {
      exit();
    }
  }

  /** Calls of {@link #release}, for tests, see {@link #size()} */
  public int getReleaseCount() {
    enter();
    try {
      return releaseCount;
    } finally {
      exit();
    }
  }

}
