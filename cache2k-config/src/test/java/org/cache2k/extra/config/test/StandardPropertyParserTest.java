// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.extra.config.generic.StandardPropertyParser;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.cache2k.extra.config.generic.StandardPropertyParser.parseLongWithUnitSuffix;

/**
 * @author Jens Wilke
 */
public class StandardPropertyParserTest {

  @Test
  public void parseLong_123M() {
    assertThat(parseLongWithUnitSuffix("123M")).isEqualTo(123 * 1000 * 1000);
  }

  @Test
  public void parseLong_123() {
    assertThat(parseLongWithUnitSuffix("123")).isEqualTo(123);
  }

  @Test
  public void parseLong_123_5678() {
    assertThat(parseLongWithUnitSuffix("123_5678")).isEqualTo(1235678);
  }

  @Test
  public void parseLong_123xy() {
    assertThatCode(() -> {
      StandardPropertyParser.parseLongWithUnitSuffix("123xy");
    }).isInstanceOf(NumberFormatException.class);
  }

  @Test
  public void parseLong_xy() {
    assertThatCode(() -> {
      StandardPropertyParser.parseLongWithUnitSuffix("xy");
    }).isInstanceOf(NumberFormatException.class);
  }

}
