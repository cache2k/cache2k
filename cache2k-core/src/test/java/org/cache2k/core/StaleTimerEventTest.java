// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.core.operation.Operations;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.test.core.StaticUtil.enforceWiredCache;

/**
 * A timer event that arrives after the entry was updated or its timer was replaced does
 * nothing. Concurrent tests get there only by chance, when an update races with the timer.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
@Category(FastTests.class)
public class StaleTimerEventTest extends TestingBase {

  @Test
  public void heapCache() {
    check(builder().build());
  }

  @Test
  public void wiredCache() {
    check(enforceWiredCache(builder()).build());
  }

  private void check(Cache<Integer, Integer> c) {
    try {
      c.put(1, 1);
      BaseCache<Integer, Integer> bc = (BaseCache<Integer, Integer>) c;
      bc.execute(1, Operations.SINGLETON.refresh);
      bc.execute(1, Operations.SINGLETON.expireEvent);
      HeapCache<Integer, Integer> heap = c instanceof WiredCache
        ? ((WiredCache) c).getHeapCache() : (HeapCache<Integer, Integer>) c;
      Entry<Integer, Integer> e = heap.lookupEntry(1);
      Object staleTask = new Object();
      bc.timerEventExpireEntry(e, staleTask);
      bc.timerEventRefresh(e, staleTask);
      assertThat(c.peek(1)).isEqualTo(1);
    } finally {
      c.close();
    }
  }

}
