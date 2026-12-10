// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.tests;

import org.jsr107.tck.testutil.TestSupport;
import org.junit.After;
import org.junit.Before;

import javax.cache.Cache;
import javax.cache.configuration.MutableConfiguration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;


/**
 * @author Jens Wilke
 */
public abstract class AdditionalTestSupport<K, V> extends TestSupport {

  private AutoCloseable builderResources;

  protected Cache<K, V> cache;

  @Before
  public void setUp() {
    MutableConfiguration<K, V> config = newMutableConfiguration();
    ConfigurationBuilder<K, V> builder = new ConfigurationBuilder<>(config);
    builderResources = builder;
    extraSetup(builder);
    cache = getCacheManager().createCache(getTestCacheName(), config);
  }

  @After
  public void tearDown() throws Exception {
    getCacheManager().destroyCache(getTestCacheName());
    builderResources.close();
  }

  abstract protected MutableConfiguration<K, V> newMutableConfiguration();

  protected void extraSetup(ConfigurationBuilder<K, V> builder) { }

  public static <T> Set<T> keys(T... keys) {
    return new HashSet<>(Arrays.asList(keys));
  }

}
