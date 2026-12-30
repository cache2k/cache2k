// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.pinpoint.Await.joinThread;
import static org.cache2k.pinpoint.Await.waitFor;

/**
 * An operation locks an entry that another thread removed from the hash in the meantime.
 * Operations that modify the entry retry with a new entry and count a gone spin,
 * removing operations find nothing to remove.
 *
 * <p>The race is made deterministic: the test holds the lock of the entry, waits until
 * the operation blocks on it and removes the entry before releasing the lock.
 */
@Category(FastTests.class)
public class GoneEntryRaceTest extends TestingBase {

  private static final int KEY = 1;

  private Cache<Integer, Integer> cache() {
    return builder().build();
  }

  private Cache<Integer, Integer> loadingCache() {
    return builder().loader(key -> key + 4711).build();
  }

  private HeapCache<Integer, Integer> heapCache(Cache<Integer, Integer> c) {
    return c.requestInterface(HeapCache.class);
  }

  /**
   * Run the operation in another thread, while it is blocked on the entry lock,
   * remove the entry.
   */
  private <T> T raceWithRemove(Cache<Integer, Integer> c, Callable<T> operation)
    throws Exception {
    HeapCache<Integer, Integer> hc = heapCache(c);
    Entry<Integer, Integer> e = hc.lookupOrNewEntry(KEY);
    AtomicReference<T> result = new AtomicReference<>();
    AtomicReference<Throwable> exception = new AtomicReference<>();
    Thread t = new Thread(() -> {
      try {
        result.set(operation.call());
      } catch (Throwable ex) {
        exception.set(ex);
      }
    }, "GoneEntryRaceTest");
    synchronized (e) {
      t.start();
      waitFor("operation blocks on the entry lock",
        () -> t.isAlive() && t.getState() == Thread.State.BLOCKED);
      hc.removeEntry(e);
    }
    joinThread(t);
    if (exception.get() != null) {
      throw new AssertionError("operation failed", exception.get());
    }
    synchronized (e) {
      assertThat(e.isGone()).isTrue();
    }
    return result.get();
  }

  private void assertRetried() {
    assertThat(getInfo().getGoneSpinCount()).as("goneSpin").isEqualTo(1);
  }

  @Test
  public void put() throws Exception {
    Cache<Integer, Integer> c = cache();
    raceWithRemove(c, () -> { c.put(KEY, 2); return null; });
    assertRetried();
    assertThat(c.peek(KEY)).isEqualTo(2);
  }

  @Test
  public void putIfAbsent() throws Exception {
    Cache<Integer, Integer> c = cache();
    assertThat(raceWithRemove(c, () -> c.putIfAbsent(KEY, 2))).isTrue();
    assertRetried();
    assertThat(c.peek(KEY)).isEqualTo(2);
  }

  @Test
  public void peekAndPut() throws Exception {
    Cache<Integer, Integer> c = cache();
    assertThat(raceWithRemove(c, () -> c.peekAndPut(KEY, 2))).isNull();
    assertRetried();
    assertThat(c.peek(KEY)).isEqualTo(2);
  }

  @Test
  public void peekAndReplace() throws Exception {
    Cache<Integer, Integer> c = cache();
    assertThat(raceWithRemove(c, () -> c.peekAndReplace(KEY, 2))).isNull();
    assertRetried();
    assertThat(c.containsKey(KEY)).isFalse();
  }

  @Test
  public void computeIfAbsent() throws Exception {
    Cache<Integer, Integer> c = cache();
    assertThat(raceWithRemove(c, () -> c.computeIfAbsent(KEY, k -> 2))).isEqualTo(2);
    assertRetried();
    assertThat(c.peek(KEY)).isEqualTo(2);
  }

  @Test
  public void getWithLoader() throws Exception {
    Cache<Integer, Integer> c = loadingCache();
    assertThat(raceWithRemove(c, () -> c.get(KEY))).isEqualTo(KEY + 4711);
    assertRetried();
  }

  @Test
  public void getEntryWithLoader() throws Exception {
    Cache<Integer, Integer> c = loadingCache();
    assertThat(raceWithRemove(c, () -> c.getEntry(KEY).getValue())).isEqualTo(KEY + 4711);
    assertRetried();
  }

  /**
   * Used by {@code reloadAll}.
   */
  @Test
  public void loadAndReplace() throws Exception {
    Cache<Integer, Integer> c = loadingCache();
    HeapCache<Integer, Integer> hc = heapCache(c);
    assertThat(raceWithRemove(c, () -> hc.loadAndReplace(KEY).getValueOrException()))
      .isEqualTo(KEY + 4711);
    assertRetried();
  }

  @Test
  public void containsAndRemove() throws Exception {
    Cache<Integer, Integer> c = cache();
    c.put(KEY, 2);
    assertThat(raceWithRemove(c, () -> c.containsAndRemove(KEY))).isFalse();
  }

  @Test
  public void removeIfEquals() throws Exception {
    Cache<Integer, Integer> c = cache();
    c.put(KEY, 2);
    assertThat(raceWithRemove(c, () -> c.removeIfEquals(KEY, 2))).isFalse();
  }

  @Test
  public void peekAndRemove() throws Exception {
    Cache<Integer, Integer> c = cache();
    c.put(KEY, 2);
    assertThat(raceWithRemove(c, () -> c.peekAndRemove(KEY))).isNull();
  }

}
