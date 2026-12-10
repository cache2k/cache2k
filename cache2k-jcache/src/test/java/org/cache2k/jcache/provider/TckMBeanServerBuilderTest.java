// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import org.cache2k.jcache.provider.tckGlue.TckMBeanServerBuilder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * @author Jens Wilke
 */
public class TckMBeanServerBuilderTest {

  /**
   * For test coverage
   */
  @Test
  public void test() {
    TckMBeanServerBuilder.WrapperMBeanServerDelegate v =
      new TckMBeanServerBuilder.WrapperMBeanServerDelegate();
    assertNotNull(v.getMBeanServerId());
    assertNotNull(v.getImplementationVendor());
    assertNotNull(v.getImplementationVersion());
  }

}
