// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.example;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

/**
 * Example how to replicate time to idle semantics by updating the
 * expiry time on each access.
 *
 * @author Jens Wilke
 */
public class TimeToIdleExampleTest {

  /**
   * Store, get, and get a non existing mapping
   */
  @Test
  public void test() {
    WrappedCache<Integer, Integer> wrappedCache =
      new WrappedCache<>(Cache2kBuilder.of(Integer.class, Integer.class).build());
    wrappedCache.get(123);
    wrappedCache.put(123, 123);
    wrappedCache.get(123);
    wrappedCache.close();
  }

  public class WrappedCache<K, V> {
    private final long expireAfterAccess = TimeUnit.MINUTES.toMillis(5);
    private final Cache<K, V> cache;
    public WrappedCache(Cache<K, V> cache) { this.cache = cache; }
    /** Store new value and update expiry time. */
    public void put(K key, V value) {
      cache.mutate(key, entry -> {
        entry.setValue(value);
        entry.setExpiryTime(entry.getStartTime() + expireAfterAccess);
      });
    }
    /**
     * Access mapped value and update expiry time. Updating the expiry time has no
     * effect if no mapping is present.
     */
    public V get(K key) {
      return cache.invoke(key, entry -> {
        entry.setExpiryTime(entry.getStartTime() + expireAfterAccess);
        return entry.getValue();
      });
    }
    public void close() {
      cache.close();
    }
    @Override
    public String toString() {
      return cache.toString();
    }
  }

}
