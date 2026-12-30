// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.stress;

import org.cache2k.api.Cache;
import org.cache2k.pinpoint.stress.pairwise.ActorPair;
import org.cache2k.pinpoint.stress.pairwise.ActorPairSingleType;

/**
 * For actors on a cache key
 *
 * @author Jens Wilke
 */
@SuppressWarnings({"NullAway", "nullness"})
public abstract class CacheKeyActorPair<R, K, V> implements ActorPair<R, R>, Cloneable {

  protected Cache<K, V> cache;
  protected K key;

  public CacheKeyActorPair<R, K, V> setCache(Cache<K, V> cache) {
    this.cache = cache;
    return this;
  }

  public CacheKeyActorPair<R, K, V> setKey(K key) {
    this.key = key;
    return this;
  }

  public V value() {
    return cache.peek(key);
  }

  @Override
  protected Object clone() {
    try {
      return super.clone();
    } catch (CloneNotSupportedException neverHappens) {
      throw new UnsupportedOperationException();
    }
  }

}
