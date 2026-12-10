// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import javax.cache.Cache;
import javax.cache.configuration.CompleteConfiguration;
import javax.cache.configuration.Configuration;
import javax.cache.management.CacheMXBean;

/**
 * @author Jens Wilke
 */
public class JCacheJmxCacheMXBean implements CacheMXBean {

  private final Cache<?, ?> cache;

  public JCacheJmxCacheMXBean(Cache cache) {
    this.cache = cache;
  }

  @Override
  public String getKeyType() {
    return configuration().getKeyType().getName();
  }

  @Override
  public String getValueType() {
    return configuration().getValueType().getName();
  }

  @Override
  public boolean isManagementEnabled() {
    return completeConfiguration().isManagementEnabled();
  }

  @Override
  public boolean isReadThrough() {
    return completeConfiguration().isReadThrough();
  }

  @Override
  public boolean isStatisticsEnabled() {
    return completeConfiguration().isStatisticsEnabled();
  }

  @Override
  public boolean isStoreByValue() {
    return configuration().isStoreByValue();
  }

  @Override
  public boolean isWriteThrough() {
    return completeConfiguration().isWriteThrough();
  }

  @SuppressWarnings("unchecked")
  private Configuration<?, ?> configuration() {
    return cache.getConfiguration(Configuration.class);
  }

  @SuppressWarnings("unchecked")
  CompleteConfiguration<?, ?> completeConfiguration() {
    return cache.getConfiguration(CompleteConfiguration.class);
  }

}
