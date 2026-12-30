// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.jmx;

import org.cache2k.api.Cache;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheInfo;
import org.cache2k.core.common.AbstractCacheStatistics;

/**
 * Provide updating statistics.
 *
 * @author Jens Wilke
 */
class CacheStatisticsMXBeanImpl
  extends AbstractCacheStatistics implements CacheStatisticsMXBean {

  private final Cache<?, ?> cache;

  public CacheStatisticsMXBeanImpl(Cache<?, ?> cache) {
    this.cache = cache;
  }

  /** Request new info all the */
  @Override
  protected InternalCacheInfo info() {
    InternalCache<?, ?> cache = (InternalCache<?, ?>) this.cache.requestInterface(InternalCache.class);
    return cache.getInfo();
  }

}
