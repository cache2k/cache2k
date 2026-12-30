// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite;

import org.assertj.core.api.Assertions;
import org.cache2k.api.operation.CacheControl;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.api.operation.Weigher;
import org.cache2k.testsuite.support.AbstractCacheTester;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class CacheControlTest<K, V> extends AbstractCacheTester<K, V> {

  @Test
  public void initial() {
    init();
    assertThat(CacheControl.of(cache).getTimeReference()).isSameAs(TimeReference.DEFAULT);
    waitFor(CacheControl.of(cache).close());
    assertThat(cache.isClosed()).isTrue();
  }

  @Test
  public void removeAll() {
    init();
    put(k0, v0);
    put(k1, v1);
    assertThat(asMap().size()).isEqualTo(2);
    waitFor(CacheControl.of(cache).removeAll());
    assertThat(asMap().size()).isEqualTo(0);
  }

  @Test
  public void getCapacityLimitWithWeigher() {
    init(b -> b
      .maximumWeight(1234)
      .weigher((key, value) -> 1)
      .strictEviction(true)
    );
    assertThat(CacheControl.of(cache).getCapacityLimit()).isEqualTo(1234);
  }

}
