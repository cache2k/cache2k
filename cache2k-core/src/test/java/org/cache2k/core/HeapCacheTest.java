// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheClosedException;
import org.cache2k.api.CacheEntry;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalConfig;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.api.processor.EntryProcessingException;
import org.cache2k.api.operation.CacheControl;
import org.cache2k.api.operation.CacheInfo;
import org.cache2k.api.operation.CacheOperation;
import org.junit.Test;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Set;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.cache2k.pinpoint.Await.awaitLatch;

/**
 * Unit tests for HeapCache. We test only aspects not easily reachable via the public
 * API.
 *
 * @author Jens Wilke
 */
public class HeapCacheTest {

  @Test
  public void unsupported() {
    Cache<Object, Object> c = Cache2kBuilder.forUnknownTypes().build();
    assertThatCode(() ->
      c.requestInterface(HeapCache.class).getUserCache()
    ).isInstanceOf(UnsupportedOperationException.class);
  }

  /**
   * {@code next()} works without {@code hasNext()}, and after the end it throws
   * {@link NoSuchElementException}.
   */
  @Test
  public void heapEntryIteratorNextWithoutHasNext() {
    Cache<String, String> c = Cache2kBuilder.of(String.class, String.class).build();
    HeapCache<String, String> heapCache = c.requestInterface(HeapCache.class);
    assertThatCode(() -> heapCache.iterateAllHeapEntries().next())
      .isInstanceOf(NoSuchElementException.class);
    c.put("a", "b");
    ConcurrentEntryIterator<String, String> it = heapCache.iterateAllHeapEntries();
    assertThat(it.next().getKey()).isEqualTo("a");
    assertThat(it.hasBeenIterated("a", 0)).isTrue();
    assertThatCode(it::next).isInstanceOf(NoSuchElementException.class);
    assertThatCode(it::remove).isInstanceOf(UnsupportedOperationException.class);
    c.close();
  }

  /**
   * {@code loadAll} and {@code reloadAll} with an {@link Iterable} that is not a collection.
   */
  @Test
  public void loadAllWithIterable() throws Exception {
    AtomicInteger loads = new AtomicInteger();
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
      .loader(key -> {
        loads.incrementAndGet();
        return key * 2;
      })
      .build();
    Iterable<Integer> keys = () -> Arrays.asList(1, 2, 2).iterator();
    c.loadAll(keys).get();
    assertThat(loads.get()).as("duplicate key loaded once").isEqualTo(2);
    c.reloadAll(keys).get();
    assertThat(loads.get()).isEqualTo(4);
    assertThat(c.peekAll(Arrays.asList(1, 2))).containsEntry(1, 2).containsEntry(2, 4);
    c.close();
  }

  @Test
  public void removeAbsentKey() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class).build();
    assertThat(c.removeIfEquals(1, 1)).isFalse();
    assertThat(c.peekAndRemove(1)).isNull();
    c.put(1, 1);
    assertThat(c.removeIfEquals(1, 2)).isFalse();
    assertThat(c.removeIfEquals(1, 1)).isTrue();
    c.close();
  }

  @Test
  public void entriesSize() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class).build();
    c.put(1, 1);
    c.put(2, 2);
    assertThat(c.entries().size()).isEqualTo(2);
    c.close();
  }

  @Test
  public void requestInterface() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class).build();
    assertThat(c.requestInterface(ConcurrentMap.class)).isInstanceOf(ConcurrentMap.class);
    assertThat(c.requestInterface(Map.class)).isInstanceOf(ConcurrentMap.class);
    assertThat(c.requestInterface(CacheInfo.class)).isInstanceOf(CacheControl.class);
    assertThat(c.requestInterface(CacheOperation.class)).isInstanceOf(CacheControl.class);
    assertThat(c.requestInterface(CacheControl.class)).isNotNull();
    c.close();
  }

  /**
   * The iteration stops with an exception when the cache is closed meanwhile.
   */
  @Test
  public void iterateAfterClose() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class).build();
    c.put(1, 1);
    c.put(2, 2);
    Iterator<CacheEntry<Integer, Integer>> it = c.entries().iterator();
    it.next();
    c.close();
    assertThatCode(() -> { it.hasNext(); it.next(); })
      .isInstanceOf(CacheClosedException.class);
  }

  /**
   * The hash table expands while iterating: the iteration scans the new table again and
   * returns no key twice. The keys share hash codes, the keys inserted while iterating join
   * the collision chains of keys that were returned already.
   */
  @Test
  public void iterateWhileExpanding() {
    Cache<CollidingKey, Integer> c = Cache2kBuilder.of(CollidingKey.class, Integer.class)
      .entryCapacity(100_000)
      .build();
    int initialCount = 1_000;
    for (int i = 0; i < initialCount; i++) {
      c.put(new CollidingKey(i), i);
    }
    Set<CollidingKey> seen = new HashSet<>();
    Iterator<CollidingKey> it = c.keys().iterator();
    for (int i = 0; i < initialCount - 10; i++) {
      assertThat(seen.add(it.next())).as("unique").isTrue();
    }
    for (int i = initialCount; i < initialCount * 4; i++) {
      c.put(new CollidingKey(i), i);
    }
    while (it.hasNext()) {
      assertThat(seen.add(it.next())).as("unique").isTrue();
    }
    for (int i = 0; i < initialCount; i++) {
      assertThat(seen).as("entries present at the start are returned")
        .contains(new CollidingKey(i));
    }
    c.close();
  }

  /** Only 128 different hash codes */
  static final class CollidingKey {
    private final int value;

    CollidingKey(int value) { this.value = value; }

    @Override
    public boolean equals(Object o) {
      return o instanceof CollidingKey && ((CollidingKey) o).value == value;
    }

    @Override
    public int hashCode() { return value % 128; }

    @Override
    public String toString() { return "CollidingKey{" + value + "}"; }
  }

  /**
   * The default loader executor is created on its first use. A reference to the lazy
   * executor that is kept, e.g. by a loader, continues to work after that.
   */
  @Test
  public void lazyLoaderExecutorKeptReference() throws Exception {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class).build();
    Executor lazy = c.requestInterface(HeapCache.class).getLoaderExecutor();
    CountDownLatch done = new CountDownLatch(2);
    lazy.execute(done::countDown);
    assertThat(c.requestInterface(HeapCache.class).getLoaderExecutor())
      .as("replaced by the default executor")
      .isNotSameAs(lazy);
    lazy.execute(done::countDown);
    awaitLatch(done);
    c.close();
  }

  /**
   * An expired entry that is kept is not removed by {@code removeIfEquals}.
   */
  @Test
  public void removeIfEqualsExpiredEntry() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
      .expireAfterWrite(5, TimeUnit.MINUTES)
      .keepDataAfterExpired(true)
      .build();
    c.put(1, 1);
    c.expireAt(1, ExpiryTimeValues.NOW);
    assertThat(c.removeIfEquals(1, 1)).isFalse();
    c.close();
  }

  /**
   * An eternal cache has no timer, an expiry time in the future is rejected.
   */
  @Test
  public void eternalExpireAtInFuture() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
      .eternal(true)
      .build();
    c.put(1, 1);
    long future = System.currentTimeMillis() + 60_000;
    assertThatCode(() -> c.expireAt(1, future))
      .isInstanceOf(IllegalArgumentException.class);
    assertThatCode(() -> c.expireAt(1, -future))
      .isInstanceOf(IllegalArgumentException.class);
    c.expireAt(1, ExpiryTimeValues.NOW);
    assertThat(c.containsKey(1)).isFalse();
    c.close();
  }

  /**
   * Change the maximum weight, with one eviction segment and with two.
   */
  @Test
  public void changeCapacityWithWeigher() {
    for (int segments : new int[]{1, 2}) {
      Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
        .weigher((key, value) -> value)
        .maximumWeight(10_000)
        .with(InternalConfig.class, b -> b.evictionSegmentCount(segments))
        .build();
      CacheControl.of(c).changeCapacity(5_000);
      assertThat(CacheControl.of(c).getMaximumWeight()).isGreaterThanOrEqualTo(5_000);
      c.close();
    }
  }

  /**
   * {@code load()} in an entry processor without a loader.
   */
  @Test
  public void entryProcessorLoadWithoutLoader() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class).build();
    assertThatCode(() -> c.invoke(1, entry -> entry.load()))
      .isInstanceOf(EntryProcessingException.class)
      .hasRootCauseMessage("Loader is not configured");
    c.close();
  }

  /**
   * The entry state of an entry with a sharp expiry time shows the time.
   */
  @Test
  public void entryStateSharpExpiry() {
    Cache<Integer, Integer> c = Cache2kBuilder.of(Integer.class, Integer.class)
      .expireAfterWrite(5, TimeUnit.MINUTES)
      .build();
    c.put(1, 1);
    c.expireAt(1, -(System.currentTimeMillis() + 60_000));
    InternalCache<Integer, Integer> ic = c.requestInterface(InternalCache.class);
    assertThat(ic.getEntryState(1)).contains("nextRefreshTime(sharp)=");
    c.close();
  }

}
