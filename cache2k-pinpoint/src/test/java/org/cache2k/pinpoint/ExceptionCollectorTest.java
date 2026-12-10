// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.cache2k.pinpoint.ExceptionCollector;
import org.cache2k.pinpoint.ExpectedException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
public class ExceptionCollectorTest {

  @Test
  public void initial() {
    ExceptionCollector collector = new ExceptionCollector();
    collector.assertNoException();
    assertThat(collector.getFirstException()).isNull();
    assertThat(collector.getExceptionCount()).isEqualTo(0);
  }

  @Test
  public void oneException() {
    ExceptionCollector collector = new ExceptionCollector();
    ExpectedException exception = new ExpectedException();
    collector.runAndCatch(() -> { throw exception; } );
    assertThat(collector.getFirstException()).isSameAs(exception);
    assertThat(collector.getExceptionCount()).isEqualTo(1);
    assertThatCode(() -> collector.assertNoException())
      .isInstanceOf(AssertionError.class)
      .hasMessageContaining("No exception expected, 1 exceptions, first one propagated");
  }

  @Test
  public void twoExceptions() {
    ExceptionCollector collector = new ExceptionCollector();
    ExpectedException exception = new ExpectedException();
    ExpectedException otherException = new ExpectedException();
    collector.exception(exception);
    collector.exception(otherException);
    assertThat(collector.getFirstException()).isSameAs(exception);
    assertThat(collector.getExceptionCount()).isEqualTo(2);
    assertThatCode(() -> collector.assertNoException())
      .isInstanceOf(AssertionError.class)
      .hasMessageContaining("No exception expected, 2 exceptions, first one propagated");
  }

}
