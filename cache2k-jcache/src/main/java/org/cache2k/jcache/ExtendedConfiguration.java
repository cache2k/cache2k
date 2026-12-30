// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache;

import org.cache2k.api.config.Cache2kConfig;

import javax.cache.configuration.CompleteConfiguration;

/**
 * Extends the JCache complete configuration with an additional cache2k configuration.
 *
 * @author Jens Wilke
 */
public interface ExtendedConfiguration<K, V> extends CompleteConfiguration<K, V> {

  /**
   * Retrieve the extended cache2k configuration.
   *
   * @return cache2k configuration or null, if not needed
   */
  Cache2kConfig<K, V> getCache2kConfiguration();

}
