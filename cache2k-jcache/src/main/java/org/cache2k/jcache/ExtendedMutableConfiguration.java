// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.config.Cache2kConfig;

import javax.cache.configuration.Factory;
import javax.cache.configuration.MutableConfiguration;

/**
 * Extends the JCache mutable configuration with an additional cache2k configuration.
 *
 * @author Jens Wilke
 */
public final class ExtendedMutableConfiguration<K, V>
  extends MutableConfiguration<K, V> implements ExtendedConfiguration<K, V> {

  /**
   * The preferred way to construct a JCache based on a cache2k configuration.
   * It is not needed to set any original parameters from {@link MutableConfiguration}.
   * It is possible to set parameters defined by JCache, e.g.
   * {@link MutableConfiguration#setCacheLoaderFactory(Factory)}. In this case the
   * settings will be merged. See the documentation.
   *
   * @see <a href="https://cache2k.org/docs/latest/user-guide.html#jcache">User Guide - JCache</a>
   */
  public static <K, V> ExtendedMutableConfiguration<K, V> of(Cache2kBuilder<K, V> builder) {
    return of(builder.config());
  }

  public static <K, V> ExtendedMutableConfiguration<K, V> of(
    Cache2kConfig<K, V> configuration) {
    ExtendedMutableConfiguration<K, V> cfg = new ExtendedMutableConfiguration<K, V>();
    cfg.cache2kConfiguration = configuration;
    return cfg;
  }

  private Cache2kConfig<K, V> cache2kConfiguration;

  public Cache2kConfig<K, V> getCache2kConfiguration() {
    return cache2kConfiguration;
  }

  public void setCache2kConfiguration(Cache2kConfig<K, V> cache2kConfiguration) {
    this.cache2kConfiguration = cache2kConfiguration;
  }

}
