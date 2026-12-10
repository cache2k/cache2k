// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.stress;

import org.cache2k.Cache;
import org.cache2k.testing.category.SlowTests;
import org.junit.experimental.categories.Category;

import static org.junit.Assert.assertEquals;

/**
 * @author Jens Wilke
 */
@SuppressWarnings({"NullAway", "nullness"})
@Category(SlowTests.class)
public class EntryProcessorPairwiseStressTest extends AtomicOperationsPairwiseStressTest {

  public EntryProcessorPairwiseStressTest(Object obj) {
    super(obj);
  }

  private static void increment(Cache<Integer, Integer> cache, int key, int count) {
    for (int i = 0; i < count; i++) {
      cache.mutate(key, entry -> entry.setValue(entry.getValue() + 1));
    }
  }

  static class EntryProcessorAtomicIncrement extends CacheKeyActorPair<Void, Integer, Integer> {
    int countPerActor = 100;
    public void setup() {
      cache.put(key, 0); }
    public Void actor1() { increment(cache, key, countPerActor); return null; }
    public Void actor2() { increment(cache, key, countPerActor); return null; }
    public void check(Void r1, Void r2) {
      assertEquals("result after concurrent increments", countPerActor * 2, (int) value());
    }
  }

}
