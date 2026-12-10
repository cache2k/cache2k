// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.test.util.TestingBase;
import org.junit.Test;

/**
 * @author Jens Wilke
 */
public class EvictionTest extends TestingBase  {

  @Test(expected = IllegalArgumentException.class)
  public void illegalCapacity() {
    builder(Integer.class, Integer.class)
      .entryCapacity(0)
      .build();
  }

  @Test(expected = IllegalArgumentException.class)
  public void missingMaximumWeight() {
    builder(Integer.class, Integer.class)
      .weigher((key, value) -> 123)
      .build();
  }

}
