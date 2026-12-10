// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit tests for HeapCache. We test only aspects not easily reachable via the public
 * API.
 *
 * @author Jens Wilke
 */
public class HeapCacheTest {

  @Test
  public void unsupported() {
    Cache<Object, Object> c = Cache2kBuilder.forUnknownTypes().build();
    assertThatCode(() ->
      c.requestInterface(HeapCache.class).getUserCache()
    ).isInstanceOf(UnsupportedOperationException.class);
  }

}
