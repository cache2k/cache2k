// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.stress;

import org.cache2k.api.Cache2kBuilder;
import static org.junit.Assert.*;

import org.cache2k.api.CacheEntry;
import org.jspecify.annotations.Nullable;
import org.cache2k.pinpoint.stress.pairwise.ActorPair;
import org.cache2k.testing.category.SlowTests;
import org.cache2k.testsuite.support.StaticUtil;
import org.junit.experimental.categories.Category;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.runners.Parameterized.Parameters;

/**
 * Concurrent test suite for atomic operations
 *
 * @author Jens Wilke
 */
@RunWith(Parameterized.class)
@Category(SlowTests.class)
@SuppressWarnings({"NullAway", "nullness"})
public class AtomicOperationsPairwiseStressIT extends PairwiseTestingBase {

  public AtomicOperationsPairwiseStressIT(Object obj) {
    super(obj);
  }

  @Parameters
  public static Iterable<Object[]> data() {
    List l = new ArrayList();
    l.add(new Object[]{new BuilderAugmenter() {
      @Override
      public <K, V> Cache2kBuilder<K, V> augment(Cache2kBuilder<K, V> b) { return b; }
    } });
    l.add(new Object[]{new BuilderAugmenter() {
      @Override
      public <K, V> Cache2kBuilder<K, V> augment(Cache2kBuilder<K, V> b) {
        StaticUtil.enforceWiredCache(b); return b;
      }
    } });
    return l;
  }

  static class ReplaceIfEquals1 extends CacheKeyActorPair<Boolean, Integer, Integer> {
    public void setup() {
      cache.put(key, 10);
    }
    public Boolean actor1() {
      return cache.replaceIfEquals(key, 10, 20);
    }
    public Boolean actor2() {
      return cache.replaceIfEquals(key, 10, 30);
    }
    public void check(Boolean r1, Boolean r2) {
      assertTrue("one actor wins", r1 != r2);
      assertEquals("cached value", r1 ? 20 : 30, (int) value());
    }
  }

  static class ReplaceIfEquals2 extends CacheKeyActorPair<Boolean, Integer, Integer> {
    public void setup() {
      cache.put(key, 10);
    }
    public Boolean actor1() {
      return cache.replaceIfEquals(key, 10, 20);
    }
    public Boolean actor2() {
      return cache.replaceIfEquals(key, 20, 30);
    }
    public void check(Boolean r1, Boolean r2) {
      assertTrue(!(r1 && r2) || value() == 30);
      assertTrue(!(r1 != r2) || (value() == 20 && r1));
    }
  }

  static class PutIfAbsent1 extends CacheKeyActorPair<Boolean, Integer, Integer> {
    public void setup() {
      cache.remove(key);
    }
    public Boolean actor1() {
      return cache.putIfAbsent(key, 10);
    }
    public Boolean actor2() {
      return cache.putIfAbsent(key, 20);
    }
    public void check(Boolean r1, Boolean r2) {
      assertTrue(r1 != r2);
      assertTrue(!r1 || value() == 10);
      assertTrue(!r2 || value() == 20);
    }
  }

  static class Replace1 extends CacheKeyActorPair<Boolean, Integer, Integer> {
    public void setup() {
      cache.remove(key);
    }
    public Boolean actor1() {
      cache.put(key, 10);
      return true;
    }
    public Boolean actor2() {
      return cache.replace(key, 20);
    }
    public void check(Boolean r1, Boolean r2) {
      assertEquals(r2 ? 20 : 10, (int) value());
    }
  }

  static class PeekAndRemove1 extends CacheKeyActorPair<Integer, Integer, Integer> {
    public void setup() {
      cache.put(key, 10);
    }
    public @Nullable Integer actor1() {
      return cache.peekAndRemove(key);
    }
    public Integer actor2() {
      return cache.peekAndRemove(key);
    }
    public void check(Integer r1, Integer r2) {
      assertNull(value());
      assertTrue(r1 != null || r2 != null);
      assertTrue(r1 != r2);
      assertTrue(!(r1 == null) || r2 == 10);
      assertTrue(!(r2 == null) || r1 == 10);
    }
  }

  static class PeekAndRemove2 extends CacheKeyActorPair<Integer, Integer, Integer> {
    public void setup() {
      cache.remove(key);
    }
    public Integer actor1() {
      cache.put(key, 10);
      return null;
    }
    public Integer actor2() {
      return cache.peekAndRemove(key);
    }
    public void check(Integer r1, Integer r2) {
      assertTrue(!(r2 != null) || (r2 == 10 && value() == null));
      assertTrue(!(r2 == null) || value() == 10);
    }
  }

  static class ContainsAndRemove1 extends CacheKeyActorPair<Boolean, Integer, Integer> {
    public void setup() {
      cache.put(key, 10);
    }
    public Boolean actor1() {
      return cache.containsAndRemove(key);
    }
    public Boolean actor2() {
      return cache.containsAndRemove(key);
    }
    public void check(Boolean r1, Boolean r2) {
      assertNull(value());
      assertTrue(r1 != r2);
      assertTrue(r1 || r2);
    }
  }

  static class ContainsAndRemove2 extends CacheKeyActorPair<Boolean, Integer, Integer> {
    public void setup() {
      cache.remove(key);
    }
    public Boolean actor1() {
      cache.put(key, 10);
      return false;
    }
    public Boolean actor2() {
      return cache.containsAndRemove(key);
    }
    public void check(Boolean r1, Boolean r2) {
      assertTrue(!r2 || value() == null);
      assertTrue(r2 || value() == 10);
    }
  }

  static class PeekAndPut1 extends CacheKeyActorPair<Integer, Integer, Integer> {
    public void setup() { cache.remove(key); }
    public Integer actor1() { return cache.peekAndPut(key, 20); }
    public Integer actor2() { return cache.peekAndPut(key, 30); }
    public void check(Integer r1, Integer r2) {
      Integer value = value();
      assertTrue("one actor sees no mapping", r1 == null || r2 == null);
      assertTrue(!(r1 == null) || (value == 30 && r2 == 20));
      assertTrue(!(r2 == null) || (value == 20 && r1 == 30));
    }
  }

  static class PeekAndReplace1 extends CacheKeyActorPair<Integer, Integer, Integer> {
    public void setup() {
      cache.put(key, 10);
    }
    public Integer actor1() {
      return cache.peekAndReplace(key, 20);
    }
    public Integer actor2() {
      return cache.peekAndReplace(key, 30);
    }
    public void check(Integer r1, Integer r2) {
      assertTrue(!(r1 == 30) || (value() == 20 && r2 == 10));
      assertTrue(!(r1 == 10) || (value() == 30 && r2 == 20));
      assertTrue(!(r2 == 20) || (value() == 30 && r1 == 10));
      assertTrue(!(r2 == 10) || (value() == 20 && r1 == 30));
    }
  }

  static class ComputeIfAbsent1 extends CacheKeyActorPair<Integer, Integer, Integer> {
    final AtomicInteger count = new AtomicInteger(0);
    public void setup() {
      count.set(0);
      cache.remove(key);
    }
    public Integer actor1() {
      return cache.computeIfAbsent(key, k -> {
        count.getAndIncrement();
        return 1;
      });
    }
    public Integer actor2() {
      return cache.computeIfAbsent(key, k -> {
          count.getAndIncrement();
          return 2;
        });
    }
    public void check(Integer r1, Integer r2) {
      assertEquals("compute called once", 1, count.get());
      assertEquals("actor sees computed value of the other", r1, r2);
      assertEquals(r1, value());
    }
  }

  /**
   * Remove and entry and place a new one. Check that an update in the hash structure
   * is seen my another thread after the cache operation is completed.
   */
  static class ReplacedEntryPresent extends CacheKeyActorPair<Integer, Integer, Integer> {
    final AtomicInteger count = new AtomicInteger(0);
    public void setup() {
      cache.put(key, 1);
    }
    public Integer actor1() {
      // we need to do it twice
      cache.remove(key);
      cache.put(key, 2);
      cache.remove(key);
      cache.put(key, 3);
      return 0;
    }
    public Integer actor2() { return 0; }
    public void check(Integer r1, Integer r2) {
      CacheEntry e = cache.getEntry(key);
      assertNotNull("Mapping present", e);
      assertEquals(3, e.getValue());
    }
  }

}
