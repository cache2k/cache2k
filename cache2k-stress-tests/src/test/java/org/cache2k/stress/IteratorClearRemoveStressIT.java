// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.stress.StressTestingBase;

import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.api.Cache;
import org.cache2k.api.CacheEntry;

import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Iterator;
import java.util.Random;


/**
 * Should trigger a clear()/remove() race. Only would fail with clock pro.
 *
 * e.g.
 Thread task exception:
java.lang.AssertionError
	at org.cache2k.core.ClockProPlusCache.removeEntryFromReplacementList(ClockProPlusCache.java:154)
	at org.cache2k.core.HeapCache.removeEntry(HeapCache.java:1156)
	at org.cache2k.core.HeapCache.removeWithFlag(HeapCache.java:1401)
	at org.cache2k.core.HeapCache.containsAndRemove(HeapCache.java:1371)
	at org.cache2k.core.HeapCache.remove(HeapCache.java:1416)
	at org.cache2k.core.HeapCache$IteratorFilterEntry2Entry.remove(HeapCache.java:707)

 *
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class IteratorClearRemoveStressIT  extends StressTestingBase {

  @Test
  public void test() {
    final int keySpace = 987654;
    Cache<Integer, Integer>  c =
      freshCache(Integer.class, Integer.class, null, Long.MAX_VALUE, -1);
    Random random = new Random();
    Runnable inserter = () -> {
      for (int i = 0; i < 1000; i++) {
        c.put(random.nextInt(keySpace), i);
        c.put(random.nextInt(keySpace), i);
        c.put(random.nextInt(keySpace), i);
        Iterator<CacheEntry<Integer, Integer>> it = c.entries().iterator();
        if (it.hasNext()) {
          it.next();
          it.remove();
        }
      }
    };
    Runnable clearer = c::clear;
    ThreadingStressTester tst = new ThreadingStressTester();
    // give low clock speed ARM more time
    tst.setTimeoutAfterInterruptMillis(MAX_FINISH_WAIT_MILLIS);
    tst.addTask(20, inserter);
    tst.addTask(clearer);
    // tst.setTestTimeMillis(30 * 1000);
    tst.run();
    // System.out.println(c);
  }

}
