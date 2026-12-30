// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.stress;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.pinpoint.stress.pairwise.ActorPairSuite;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author Jens Wilke
 */
@RunWith(Parameterized.class)
public class PairwiseTestingBase {

  public int KEY_STEP = 1000;
  public final BuilderAugmenter augmenter;

  @Parameters
  public static Iterable<Object[]> data() {
    return Collections.emptyList();
  }

  public PairwiseTestingBase(Object obj) {
    augmenter = (BuilderAugmenter) obj;
  }

  @SuppressWarnings("unchecked")
  @Test
  public void test() {
    Cache<Integer, Integer> c =
      augmenter.augment(Cache2kBuilder.of(Integer.class, Integer.class)).build();
    ActorPairSuite suite = new ActorPairSuite();
    suite.maxParallel(5);
    int count = 0;
    for (int i = 0; i < 3; i++) {
      for (CacheKeyActorPair<?, Integer, Integer> p : actorPairs(this.getClass())) {
        suite.addPair(p.setCache(c).setKey(count));
        // make 1000 steps so we can use the key as base for bulk requests
        count += KEY_STEP;
      }
    }
    suite.run();
  }

  Iterable<CacheKeyActorPair<?, Integer, Integer>> actorPairs(Class<?> c) {
    List<CacheKeyActorPair<?, Integer, Integer>> l =
      new ArrayList<CacheKeyActorPair<?, Integer, Integer>>();
    for (Class<?> inner : c.getDeclaredClasses()) {
      if (CacheKeyActorPair.class.isAssignableFrom(inner)) {
        try {
          l.add(((CacheKeyActorPair<?, Integer, Integer>) inner.newInstance()));
        } catch (Exception e) {
          throw new RuntimeException(e);
        }
      }
    }
    return l;
  }

  interface BuilderAugmenter {
    <K, V> Cache2kBuilder<K, V> augment(Cache2kBuilder<K, V> b);
  }

}
