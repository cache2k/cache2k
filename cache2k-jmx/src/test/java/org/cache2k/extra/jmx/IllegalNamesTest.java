// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.jmx;

import org.cache2k.api.CacheManager;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.cache2k.api.Cache2kBuilder.forUnknownTypes;

/**
 * Test illegal characters in names.
 *
 * @author Jens Wilke
 */
public class IllegalNamesTest {

  @ParameterizedTest
  @ValueSource(chars = {'"', '*', '{', '}', '[', ']' , ':', '=', '\\'})
  public void testCache(char illegalChar) {
    assertThatCode(() ->{
      forUnknownTypes()
        .name(IllegalNamesTest.class.getName() + "-test-with-char-" + illegalChar)
        .build();
    }).isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @ValueSource(chars = {'"', '*', '{', '}', '[', ']' , ':', '=', '\\'})
  public void testManager(char illegalChar) {
    assertThatCode(() ->{
      CacheManager.getInstance(IllegalNamesTest.class.getName() + "-char-" + illegalChar);
    }).isInstanceOf(IllegalArgumentException.class);
  }

}
