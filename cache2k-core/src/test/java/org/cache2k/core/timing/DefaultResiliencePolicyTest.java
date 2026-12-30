// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.core.HeapCache;
import org.cache2k.testing.category.FastTests;
import org.junit.After;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static java.util.concurrent.TimeUnit.MINUTES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.core.timing.TimeAgnosticTiming.EternalImmediate;
import static org.cache2k.core.timing.TimeAgnosticTiming.Immediate;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class DefaultResiliencePolicyTest {

  Cache<Integer, Integer> cache;

  @After
  public void tearDown() {
    if (cache != null) {
      cache.close();
    }
  }

  Timing extractHandler() {
    return cache.requestInterface(HeapCache.class).getTiming();
  }

  /**
   * Values do not expire, exceptions are not suppressed and an immediately
   * retry is done.
   */
  @Test
  public void eternal() {
    cache = new Cache2kBuilder<Integer, Integer>() { }
      .eternal(true)
      /* ... set loader ... */
      .build();
    assertThat(extractHandler() instanceof EternalImmediate).isTrue();
  }

  @Test
  public void expiry0() {
    cache = new Cache2kBuilder<Integer, Integer>() { }
      .expireAfterWrite(0, MINUTES)
      /* ... set loader ... */
      .build();
    assertThat(extractHandler() instanceof Immediate).isTrue();
  }

}
