// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheInfo;

import javax.cache.management.CacheStatisticsMXBean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * @author Jens Wilke; created: 2015-04-29
 */
public class JCacheJmxStatisticsMXBean implements CacheStatisticsMXBean {

  private final InternalCache cache;
  private final JCacheAdapter adapter;
  private final AtomicLong missOffset = new AtomicLong();
  private final AtomicLong putsOffset = new AtomicLong();
  private final AtomicLong getsOffset = new AtomicLong();
  private final AtomicLong evictionsOffset = new AtomicLong();
  private final AtomicLong removalsOffset = new AtomicLong();
  private final AtomicLong hitsOffset = new AtomicLong();

  public JCacheJmxStatisticsMXBean(JCacheAdapter cache) {
    this.cache = cache.cache;
    adapter = cache;
  }

  @Override
  public void clear() {
    evictionsOffset.addAndGet(getCacheEvictions());
    putsOffset.addAndGet(getCachePuts());
    getsOffset.addAndGet(getCacheGets());
    removalsOffset.addAndGet(getCacheRemovals());
    hitsOffset.addAndGet(getCacheHits());
    missOffset.addAndGet(getCacheMisses());
  }

  @Override
  public long getCacheHits() {
    InternalCacheInfo inf = getInfo();
    return calcHits(inf) - hitsOffset.get();
  }

  private long calcHits(InternalCacheInfo inf) {
    long readUsage = inf.getGetCount();
    long missCount = inf.getMissCount();
    return readUsage - missCount +
      adapter.iterationHitCorrectionCounter.get();
  }

  @Override
  public float getCacheHitPercentage() {
    InternalCacheInfo inf = getInfo();
    long hits = calcHits(inf);
    long miss = calcMisses(inf);
    if (hits == 0) {
      return 0.0F;
    }
    return (float) hits * 100F / (hits + miss);
  }

  @Override
  public long getCacheMisses() {
    InternalCacheInfo inf = getInfo();
    return calcMisses(inf) - missOffset.get();
  }

  private long calcMisses(InternalCacheInfo inf) {
    return inf.getMissCount();
  }

  @Override
  public float getCacheMissPercentage() {
    InternalCacheInfo inf = getInfo();
    return inf.getGetCount() == 0 ? 0.0F : (100.0F * inf.getMissCount() / inf.getGetCount());
  }

  @Override
  public long getCacheGets() {
    return getInfo().getGetCount() + adapter.iterationHitCorrectionCounter.get() - getsOffset.get();
  }

  @Override
  public long getCachePuts() {
    return getInfo().getPutCount() - putsOffset.get();
  }

  @Override
  public long getCacheRemovals() {
    return getInfo().getRemoveCount() - removalsOffset.get();
  }

  @Override
  public long getCacheEvictions() {
    return getInfo().getEvictedCount() - evictionsOffset.get();
  }

  @Override
  public float getAverageGetTime() {
    return (float) getInfo().getMillisPerLoad();
  }

  @Override
  public float getAveragePutTime() {
    return 0;
  }

  @Override
  public float getAverageRemoveTime() {
    return 0;
  }

  private InternalCacheInfo getInfo() {
    return cache.getInfo();
  }

}
