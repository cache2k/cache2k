// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.util;

import org.junit.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.core.util.Util.formatTime;

/**
 * @author Jens Wilke
 */
public class TimestampFormatterTest {

  /**
   * Replace the actual digits with hashes. The numeric result of the formatting depends on system
   * time. The tests just check for the actual formatting and the handing of the milliseconds.
   */
  static String hashDigits(String s) {
    return s.replaceAll("[0-9]", "#");
  }

  private static Instant toInstant(long millis) {
    return Instant.ofEpochMilli(millis);
  }

  @Test
  public void test() {
    long t0 = 0;
    assertThat(hashDigits(formatTime(toInstant(t0)))).isEqualTo("####-##-##T##:##:##");
  }

  @Test
  public void testWithMillis() {
    long t0 = 123;
    assertThat(hashDigits(formatTime(toInstant(t0)))).isEqualTo("####-##-##T##:##:##.###");
  }

  @Test
  public void testWithMillis2() {
    long t0 = 120;
    assertThat(hashDigits(formatTime(toInstant(t0)))).isEqualTo("####-##-##T##:##:##.##");
  }

}
