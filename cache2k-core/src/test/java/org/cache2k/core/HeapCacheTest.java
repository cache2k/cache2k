// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.CacheClosedException;
import org.cache2k.CacheEntry;
import org.cache2k.core.api.InternalCache;
import org.cache2k.core.api.InternalConfig;
import org.cache2k.expiry.ExpiryTimeValues;
import org.cache2k.processor.EntryProcessingException;
import org.cache2k.operation.CacheControl;
import org.cache2k.operation.CacheInfo;
import org.cache2k.operation.CacheOperation;
import org.junit.Test;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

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
