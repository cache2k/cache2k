// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.util;

import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.core.log.Log.*;
import static org.cache2k.core.util.Cache2kVersion.*;

/**
 * @author Jens Wilke; created: 2015-06-11
 */
@Category(FastTests.class)
public class Cache2kVersionTest {

  @Test
  public void testVersion() {
    String v = getVersion();
    assertThat(v).isNotNull();
    assertThat(v).isNotEqualTo("<unknown>");
    assertThat(v.equals("${version}") ||
      v.matches("[0-9]+\\..*"))
      .as("Either version is not replaced or something that looks like a version")
      .isTrue();
  }

  @Test
  public void skipVariables() {
    assertThat(isDefined("${version}")).isFalse();
  }

  @Test
  public void exception() {
    SuppressionCounter l = new SuppressionCounter();
    registerSuppression(Cache2kVersion.class.getName(), l);
    parse(new InputStream() {
      @Override
      public int read() throws IOException {
        throw new IOException("ouch");
      }
    });
    assertThat(l.getWarnCount() > 0)
      .as("a warning")
      .isTrue();
    deregisterSuppression(Cache2kVersion.class.getName());
  }

  /**
   * No resource, no version property or an empty one keep the version.
   */
  @Test
  public void keepVersionIfUndefined() {
    String v = getVersion();
    parse(null);
    parse(new ByteArrayInputStream("other=1".getBytes(StandardCharsets.ISO_8859_1)));
    parse(new ByteArrayInputStream("version=".getBytes(StandardCharsets.ISO_8859_1)));
    assertThat(getVersion()).isEqualTo(v);
    assertThat(isDefined(null)).isFalse();
    assertThat(isDefined("")).isFalse();
    assertThat(isDefined("1.0")).isTrue();
  }

}
