// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.jmx;

import org.cache2k.api.Cache;
import org.cache2k.api.operation.CacheControl;

import java.time.Instant;
import java.util.Date;

/**
 * Use the implementation from core and decorate with the JMX bean
 * interface.
 *
 * @author Jens Wilke
 */
class CacheControlMXBeanImpl implements CacheControlMXBean {

  private final Cache<?, ?> cache;

  public CacheControlMXBeanImpl(Cache<?, ?> cache) {
    this.cache = cache;
  }

  public CacheControl getCacheControl() {
    return CacheControl.of(cache);
  }

  @Override
  public String getKeyType() {
    return getCacheControl().getKeyType().getTypeName();
  }

  @Override
  public String getValueType() {
    return getCacheControl().getValueType().getTypeName();
  }

  @Override
  public String getName() {
    return getCacheControl().getName();
  }

  @Override
  public String getManagerName() {
    return getCacheControl().getManagerName();
  }

  @Override
  public long getSize() {
    return getCacheControl().getSize();
  }

  @Override
  public long getEntryCapacity() {
    return getCacheControl().getEntryCapacity();
  }

  @Override
  public long getCapacityLimit() {
    return getCacheControl().getCapacityLimit();
  }

  @Override
  public long getMaximumWeight() {
    return getCacheControl().getMaximumWeight();
  }

  @Override
  public long getTotalWeight() {
    return getCacheControl().getTotalWeight();
  }

  @Override
  public Date getCreatedTime() {
    return Date.from(getCacheControl().getCreatedTime());
  }

  @Override
  public Date getClearedTime() {
    Instant v = getCacheControl().getClearedTime();
    return v != null ? Date.from(v) : null;
  }

  @Override
  public String getImplementation() {
    return getCacheControl().getImplementation();
  }

  @Override
  public boolean isLoaderPresent() {
    return getCacheControl().isLoaderPresent();
  }

  @Override
  public boolean isWeigherPresent() {
    return getCacheControl().isWeigherPresent();
  }

  @Override
  public boolean isStatisticsEnabled() {
    return getCacheControl().isStatisticsEnabled();
  }

  @Override
  public void clear() {
    getCacheControl().clear();
  }

  @Override
  public void changeCapacity(long entryCountOrWeight) {
    getCacheControl().changeCapacity(entryCountOrWeight);
  }

}
