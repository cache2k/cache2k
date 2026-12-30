// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.core.SegmentedEviction;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheInfo;
import org.cache2k.core.internal.InternalConfig;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The eviction lock is not reentrant. The paths that re-entered the former monitor, the
 * diagnostics under the global lock, use the variants for a caller that holds the lock.
 */
@Category(FastTests.class)
public class EvictionLockTest {

  @Test
  public void reentryFailsWithAssertion() {
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .entryCapacity(100)
      .build();
    AbstractEviction lock = (AbstractEviction)
      cache.requestInterface(InternalCache.class).getEviction().getSegments()[0];
    lock.lock();
    try {
      assertThat(lock.isHeldByCurrentThread()).isTrue();
      assertThatThrownBy(lock::lock).isInstanceOf(AssertionError.class);
      assertThat(lock.tryLock()).isFalse();
    } finally {
      lock.unlock();
    }
    assertThat(lock.isHeldByCurrentThread()).isFalse();
    assertThat(lock.tryLock()).isTrue();
    lock.unlock();
    cache.close();
  }

  @Test
  public void diagnosticsOneSegment() {
    diagnostics(1, 100);
  }

  @Test
  public void diagnosticsTwoSegments() {
    diagnostics(2, 1000);
  }

  private static void diagnostics(int segments, long capacity) {
    Cache<Integer, Integer> cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .with(InternalConfig.class, b -> b.evictionSegmentCount(segments))
      .entryCapacity(capacity)
      .build();
    for (int i = 0; i < capacity * 3; i++) {
      cache.put(i, i);
    }
    InternalCache<Integer, Integer> internal = cache.requestInterface(InternalCache.class);
    assertThat(internal.getEviction() instanceof SegmentedEviction).isEqualTo(segments > 1);
    InternalCacheInfo consistent = internal.getConsistentInfo();
    assertThat(consistent.isIntegrityFailure()).isFalse();
    assertThat(consistent.toString()).contains("coldSize=");
    InternalCacheInfo info = internal.getInfo();
    assertThat(info.getSize()).isEqualTo(capacity);
    assertThat(cache.toString()).contains("hotSize=");
    assertThat(internal.getEviction().toString()).contains("maxSize=");
    assertThat(internal.getEviction().getMetrics().getSize()).isEqualTo(capacity);
    cache.close();
  }

}
