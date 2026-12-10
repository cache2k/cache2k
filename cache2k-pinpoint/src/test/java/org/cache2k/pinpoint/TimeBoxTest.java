// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
@SuppressWarnings("ConstantConditions")
public class TimeBoxTest {

  long ticks = 1000;
  TimeBox tb;

  @SuppressWarnings("SameParameterValue")
  void setup(long timeBoxTicks) {
    tb = new TimeBox(() -> ticks, timeBoxTicks);
  }

  /**
   * TimeoutError thrown directly
   */
  @Test
  void timeout() {
    setup(100);
    assertThatCode(() -> tb.expectMaybe(() -> {throw new TimeoutError(Duration.ZERO); }))
      .isInstanceOf(TimeoutError.class);
  }

  @Test
  void propagateAssertError() {
    setup(100);
    assertThatCode(() -> tb
      .perform(() -> {})
      .expectMaybe(() -> assertThat(false).isTrue()))
      .isInstanceOf(AssertionError.class);
  }

  @Test
  void propagateAssertErrorInChain() {
    setup(100);
    assertThatCode(() -> tb
      .perform(() -> {})
      .expectMaybe(() -> {})
      .within(100)
      .expectMaybe(() -> assertThat(false).isTrue())
    ).isInstanceOf(AssertionError.class);
  }

  @Test
  void suppressAssertError() {
    setup(100);
    ticks += 100;
    tb.expectMaybe(() -> assertThat(false).isTrue());
  }

  /**
   * After missing the time box, don't execute / assert anything
   */
  @Test
  void suppressAssertErrorInChain() {
    setup(100);
    ticks += 100;
    tb.expectMaybe(() -> assertThat(false).isTrue())
      .within(100)
      .perform(() -> { throw new NeverExecutedError(); } )
      .expectMaybe(() -> { throw new NeverExecutedError(); } )
      .within(100)
      .perform(() -> { throw new NeverExecutedError(); } )
      .expectMaybe(() -> { throw new NeverExecutedError(); } );
  }

}
