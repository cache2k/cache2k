// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.manager;

import org.cache2k.api.CacheManager;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
public class CacheManagerTest {

  /**
   * Defined behavior of null cache name: throw NPE
   */
  @Test
  public void getInstance_NullName() {
    assertThatCode(() -> {
      CacheManager.getInstance((String) null);
    }).isInstanceOf(NullPointerException.class);
  }

}
