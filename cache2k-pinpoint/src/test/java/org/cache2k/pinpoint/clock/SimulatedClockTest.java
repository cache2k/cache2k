// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint.clock;

import org.cache2k.pinpoint.ExpectedException;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
public class SimulatedClockTest {

  final SimulatedClock clock = new SimulatedClock(100000);
  final AtomicInteger trigger = new AtomicInteger();

  private long ticksToMillis(long v) {
    return v;
  }

  @Test
  public void scheduleAndTrigger() throws InterruptedException {
    assertThat(clock.ticks()).isEqualTo(100000);
    AtomicBoolean trigger = new AtomicBoolean();
    clock.schedule(() -> trigger.set(true), ticksToMillis(5));
    clock.sleep(10);
    assertThat(trigger.get()).isTrue();
  }

  @Test
  public void sequenceSleep0() throws InterruptedException {
    assertThat(clock.ticks()).isEqualTo(100000);
    clock.schedule(new Event(0), 0);
    clock.schedule(new Event(2), 7);
    clock.schedule(new Event(1), 1);
    assertThat(trigger.get()).isEqualTo(0);
    sleep0UntilTriggered(1);
    sleep0UntilTriggered(2);
    sleep0UntilTriggered(3);
    for (int i = 0; i < 3; i++) {
      clock.sleep(0);
    }
    assertThat(trigger.get()).isEqualTo(3);
  }

  @Test
  public void sequence0Sleep0() throws InterruptedException {
    assertThat(clock.ticks()).isEqualTo(100000);
    clock.schedule(new Event(-1), 0);
    clock.schedule(new Event(-1), 0);
    clock.schedule(new Event(-1), 0);
    sleep0UntilTriggered(3);
  }

  /**
   * {@code sleep(0)} runs an event in the future at the third call: it stops one tick before
   * the event and at its time, so a check sees the state right before it.
   */
  private void sleep0UntilTriggered(int expected) throws InterruptedException {
    for (int i = 0; i < 4 && trigger.get() < expected; i++) {
      clock.sleep(0);
    }
    assertThat(trigger.get()).isEqualTo(expected);
  }

  @Test
  public void sequenceSleepX() throws InterruptedException {
    assertThat(clock.ticks()).isEqualTo(100000);
    clock.schedule(new Event(0), 0);
    clock.schedule(new Event(3), 9);
    clock.schedule(new Event(2), 7);
    clock.schedule(new Event(1), 1);
    clock.schedule(new Event(4), Long.MAX_VALUE);
    assertThat(trigger.get()).isEqualTo(0);
    clock.sleep(ticksToMillis(10));
    assertThat(trigger.get()).isEqualTo(4);
  }

  /**
   * Just make sure toString() works / test coverage
   */
  @Test
  public void testToString()  {
    assertThat(clock.ticks()).isEqualTo(100000);
    clock.schedule(new Event(0), 0);
    clock.schedule(new Event(3), 9);
    clock.schedule(new Event(2), 7);
    clock.schedule(new Event(1), 1);
    clock.schedule(new Event(4), Long.MAX_VALUE);
    assertThat(clock.toString()).isNotNull();
  }

  @Test
  public void assertionPropagated() {
    assertThatCode(
      () -> {
        clock.schedule(() -> {
          throw new ExpectedException();
        }, 0);
        for (int i = 0; i < 3; i++) {
          clock.sleep(0);
        }
      }
    ).isInstanceOf(ExpectedException.class);
  }

  class Event implements Runnable {

    final int expectedTrigger;

    Event(int expectedTrigger) {
      this.expectedTrigger = expectedTrigger;
    }

    @Override
    public void run() {
      int count = trigger.getAndIncrement();
      if (expectedTrigger >= 0) {
        assertThat(count)
          .as("trigger sequence")
          .isEqualTo(expectedTrigger);
      }
    }
  }

  @Test
  public void clockAdvancingInBusyLoop() {
    long t0 = clock.ticks();
    //noinspection StatementWithEmptyBody
    while (clock.ticks() == t0) {
      // busy loop
    }
    assertThat(clock.ticks() > t0).isTrue();
  }

  /**
   * Clock is never moving backwards, although when multiple threads are
   * updating the wall clock value
   */
  @Test
  public void moveForward() {
    AtomicInteger countDown = new AtomicInteger(2);
    SimulatedClock specialClock = new SimulatedClock(100000) {
      @Override
      protected void injectConcurrentAdvancing() {
        now.addAndGet(countDown.getAndDecrement());
      }
    };
    specialClock.moveForward(specialClock.now.get() + 1);
    assertThat(specialClock.now.get()).isEqualTo(100003);
  }

  /**
   * A wrapped executor that runs the task in the calling thread must not leave the
   * thread in executor context, otherwise sleep no longer advances the time.
   */
  @Test
  public void sleepAdvancesAfterTaskInCallingThread() throws InterruptedException {
    Executor executor = clock.wrapExecutor(Runnable::run);
    AtomicBoolean inExecutor = new AtomicBoolean();
    executor.execute(() -> inExecutor.set(SimulatedClock.EXECUTOR_CONTEXT.get()));
    assertThat(inExecutor.get()).isTrue();
    long t0 = clock.ticks();
    clock.sleep(1000);
    assertThat(clock.ticks()).isGreaterThanOrEqualTo(t0 + 1000);
  }

  @Test
  public void wrappedExecutorCornerCases() {
    Executor executor = clock.wrapExecutor(command -> {
      throw new RejectedExecutionException();
    });
    assertThat(executor.toString()).isNotNull();
    assertThatCode(() ->
      executor.execute(() -> {}))
      .isInstanceOf(RejectedExecutionException.class);
    assertThat(clock.getTasksWaitingForExecutionCount()).isEqualTo(0);
  }

}
