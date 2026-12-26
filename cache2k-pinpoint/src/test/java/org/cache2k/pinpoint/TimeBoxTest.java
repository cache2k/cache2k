// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.cache2k.pinpoint.clock.SimulatedClock;
import org.cache2k.pinpoint.clock.PinpointClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
@SuppressWarnings("ConstantConditions")
public class TimeBoxTest {

  long ticks = 1000;
  TimeBox tb;

  /** The time of the field {@link #ticks}, set by the tests, a sleep adds to it */
  final PinpointClock clock = new PinpointClock() {
    @Override
    public long ticks() {
      return ticks;
    }

    @Override
    public void sleep(long ticks) {
      TimeBoxTest.this.ticks += ticks;
    }
  };

  @SuppressWarnings("SameParameterValue")
  void setup(long timeBoxTicks) {
    tb = new TimeBox(clock, timeBoxTicks);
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


  /**
   * The awaited state appears within the box: the expectation runs.
   */
  @Test
  void awaitMaybeWithinBox() {
    SimulatedClock clock = new SimulatedClock(true, 1000);
    AtomicBoolean appeared = new AtomicBoolean();
    AtomicBoolean expected = new AtomicBoolean();
    clock.schedule(() -> appeared.set(true), 10);
    new TimeBox(clock, 100)
      .awaitMaybe("appears", appeared::get)
      .expectMaybe(() -> expected.set(true));
    assertThat(expected.get()).isTrue();
  }

  /**
   * The box is over before the awaited state appears: nothing is expected, no exception.
   */
  @Test
  void awaitMaybeBoxOver() {
    SimulatedClock clock = new SimulatedClock(true, 1000);
    AtomicBoolean appeared = new AtomicBoolean();
    AtomicBoolean expected = new AtomicBoolean();
    clock.schedule(() -> appeared.set(true), 200);
    new TimeBox(clock, 100)
      .awaitMaybe("appears", appeared::get)
      .awaitMaybe("never", () -> false)
      .expectMaybe(() -> {
        expected.set(true);
        throw new AssertionError("not expected to run");
      });
    assertThat(expected.get()).isFalse();
  }

}
