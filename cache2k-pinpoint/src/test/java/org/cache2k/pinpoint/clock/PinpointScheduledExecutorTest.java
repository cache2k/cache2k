// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint.clock;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * The scheduled executor in simulated time, on the deterministic clock: no lag, delays exact.
 */
public class PinpointScheduledExecutorTest {

  final SimulatedClock clock = new SimulatedClock(true, 1000);
  final PinpointScheduledExecutor executor = new PinpointScheduledExecutor(clock);
  final AtomicInteger runs = new AtomicInteger();

  @Test
  public void scheduleRunsAfterDelay() throws Exception {
    ScheduledFuture<?> f = executor.schedule(runs::incrementAndGet, 100, MILLISECONDS);
    assertThat(f.getDelay(MILLISECONDS)).isEqualTo(100);
    clock.sleep(99);
    assertThat(runs.get()).isEqualTo(0);
    assertThat(f.getDelay(MILLISECONDS)).isEqualTo(1);
    clock.sleep(1);
    assertThat(runs.get()).isEqualTo(1);
    assertThat(f.isDone()).isTrue();
  }

  @Test
  public void executeRunsAtNextMove() throws Exception {
    executor.execute(runs::incrementAndGet);
    assertThat(runs.get()).isEqualTo(0);
    clock.sleep(0);
    assertThat(runs.get()).isEqualTo(1);
  }

  /** get from the test thread moves the clock, otherwise it would wait forever */
  @Test
  public void getMovesClock() throws Exception {
    ScheduledFuture<Integer> f = executor.schedule(() -> 4711, 10, SECONDS);
    assertThat(f.get()).isEqualTo(4711);
    assertThat(clock.ticks()).isGreaterThanOrEqualTo(1000 + 10_000);
  }

  @Test
  public void getTimeoutInSimulatedTime() {
    ScheduledFuture<Integer> f = executor.schedule(() -> 4711, 10, SECONDS);
    assertThatCode(() -> f.get(5, SECONDS)).isInstanceOf(TimeoutException.class);
    assertThat(f.isDone()).isFalse();
  }

  @Test
  public void exceptionInGet() {
    Future<?> f = executor.submit(() -> { throw new IllegalStateException("task"); });
    assertThatCode(f::get).isInstanceOf(ExecutionException.class)
      .hasCauseInstanceOf(IllegalStateException.class);
  }

  @Test
  public void cancelPreventsRun() throws Exception {
    ScheduledFuture<?> f = executor.schedule(runs::incrementAndGet, 100, MILLISECONDS);
    assertThat(f.cancel(false)).isTrue();
    clock.sleep(200);
    assertThat(runs.get()).isEqualTo(0);
  }

  @Test
  public void fixedRate() throws Exception {
    executor.scheduleAtFixedRate(runs::incrementAndGet, 100, 100, MILLISECONDS);
    clock.sleep(350);
    assertThat(runs.get()).as("at 100, 200 and 300").isEqualTo(3);
  }

  @Test
  public void fixedDelayCountsFromTheEndOfTheRun() throws Exception {
    executor.scheduleWithFixedDelay(() -> {
      runs.incrementAndGet();
      // the run takes time
      clock.moveForward(clock.ticks() + 50);
    }, 100, 100, MILLISECONDS);
    clock.sleep(350);
    assertThat(runs.get()).as("at 100 and 250").isEqualTo(2);
  }

  @Test
  public void periodicCancelled() throws Exception {
    ScheduledFuture<?> f =
      executor.scheduleAtFixedRate(runs::incrementAndGet, 100, 100, MILLISECONDS);
    clock.sleep(150);
    f.cancel(false);
    clock.sleep(500);
    assertThat(runs.get()).isEqualTo(1);
  }

  @Test
  public void shutdown() throws Exception {
    executor.schedule(runs::incrementAndGet, 100, MILLISECONDS);
    executor.scheduleAtFixedRate(runs::incrementAndGet, 10, 10, MILLISECONDS);
    executor.shutdown();
    assertThat(executor.isShutdown()).isTrue();
    assertThatCode(() -> executor.execute(runs::incrementAndGet))
      .isInstanceOf(RejectedExecutionException.class);
    assertThat(executor.awaitTermination(1, SECONDS)).isTrue();
    assertThat(executor.isTerminated()).isTrue();
    assertThat(runs.get()).as("the delayed task, not the periodic one").isEqualTo(1);
  }

  @Test
  public void shutdownNow() throws Exception {
    executor.schedule(runs::incrementAndGet, 100, MILLISECONDS);
    executor.schedule(runs::incrementAndGet, 200, MILLISECONDS);
    List<Runnable> notRun = executor.shutdownNow();
    assertThat(notRun).hasSize(2);
    clock.sleep(300);
    assertThat(runs.get()).isEqualTo(0);
    assertThat(executor.isTerminated()).isTrue();
  }

  @Test
  public void awaitTerminationTimeoutInSimulatedTime() throws Exception {
    executor.schedule(runs::incrementAndGet, 10, SECONDS);
    executor.shutdown();
    assertThat(executor.awaitTermination(5, SECONDS)).isFalse();
    assertThat(executor.awaitTermination(10, SECONDS)).isTrue();
  }

  @Test
  public void invokeAll() throws Exception {
    List<Callable<Integer>> tasks = Arrays.asList(() -> 1, () -> 2, () -> 3);
    List<Future<Integer>> results = executor.invokeAll(tasks);
    assertThat(results).hasSize(3);
    assertThat(results.get(2).get()).isEqualTo(3);
  }

  @Test
  public void invokeAnyFirstSuccess() throws Exception {
    List<Callable<Integer>> tasks = Arrays.asList(
      () -> { throw new IllegalStateException("first fails"); }, () -> 2);
    assertThat(executor.invokeAny(tasks)).isEqualTo(2);
  }

  @Test
  public void invokeAnyAllFail() {
    List<Callable<Integer>> tasks = Arrays.asList(
      () -> { throw new IllegalStateException("one"); },
      () -> { throw new IllegalStateException("two"); });
    assertThatCode(() -> executor.invokeAny(tasks)).isInstanceOf(ExecutionException.class);
  }

}
