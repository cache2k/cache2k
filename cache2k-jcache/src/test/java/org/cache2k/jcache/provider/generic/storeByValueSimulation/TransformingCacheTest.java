// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.generic.storeByValueSimulation;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Set;

/**
 * @author Jens Wilke
 */
public class TransformingCacheTest {

  /**
   * For test coverage, everything else is tested via TCK.
   */
  @Test
  public void coverage() {
    Set<Object> target = TransformingCacheProxy.compactSet(Collections.EMPTY_SET, null);
    Assertions.assertThatCode(() ->
      target.iterator().remove()
    ).isInstanceOf(UnsupportedOperationException.class);
  }

}
