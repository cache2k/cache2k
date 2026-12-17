// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.junit.Test;

import java.util.Arrays;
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

}
