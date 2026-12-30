// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.jmx;

import org.cache2k.api.Cache;
import org.junit.jupiter.api.Test;

import javax.management.MBeanInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.Cache2kBuilder.forUnknownTypes;
import static org.cache2k.extra.jmx.JmxSupportTest.getCacheInfo;

/**
 * Test legal characters in names.
 *
 * @author Jens Wilke
 */
public class LegalNamesTest {

  private static final String LEGAL_CHARACTERS =
    ",-()~_.+!'%#";

  @Test
  public void testCache() throws Exception {
    for (char aChar : LEGAL_CHARACTERS.toCharArray()) {
      String name = LegalNamesTest.class.getName() + "-test-with-char-" + aChar;
      Cache c = forUnknownTypes()
        .name(name)
        .enable(JmxSupport.class)
        .build();
      assertThat(c.getCacheManager().getName()).isEqualTo("default");
      assertThat(c.getCacheManager().isDefaultManager()).isTrue();
      assertThat(c.getName()).isEqualTo(name);
      MBeanInfo inf = getCacheInfo(c.getName());
      assertThat(inf).isNotNull();
      c.close();
    }
  }

}
