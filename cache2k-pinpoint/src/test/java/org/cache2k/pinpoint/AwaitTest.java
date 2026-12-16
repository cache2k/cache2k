// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
public class AwaitTest {

  Await.YieldCpu yield = () -> { };

  @Test
  public void okay() {
    new Await(yield).await(() -> true);
    AtomicInteger count = new AtomicInteger(2);
    new Await(yield).await(() -> count.decrementAndGet() == 0);
  }

  @Test
  public void timeout() {
    assertThatCode(() -> {
      new Await(yield).await("text", Duration.ZERO, () -> false);
    }).isInstanceOf(TimeoutError.class)
      .hasMessageContaining("text");
    assertThatCode(() -> {
      new Await(yield).await(null, Duration.ZERO, () -> false);
    }).isInstanceOf(TimeoutError.class);
  }

  @Test
  public void interrupted() {
    Await.YieldCpu yield = () -> {
      throw new InterruptedException();
    };
    assertThatCode(() -> {
      new Await(yield).await("text", PinpointParameters.TIMEOUT, () -> false);
    }).isInstanceOf(CaughtInterruptedExceptionError.class);
  }

  @Test
  void waitForYields() {
    AtomicInteger count = new AtomicInteger(3);
    Await.waitFor(() -> count.decrementAndGet() == 0);
    Await.waitFor("text", () -> true);
    assertThat(count.get()).isEqualTo(0);
  }

  @Test
  void blockingCallsReturn() throws Exception {
    Await.awaitLatch(new CountDownLatch(0));
    Await.acquirePermit(new Semaphore(1));
    Thread thread = new Thread(() -> { });
    thread.start();
    Await.joinThread(thread);
  }

  @Test
  void blockingCallsTimeout() throws Exception {
    assertThatCode(() -> Await.awaitLatch(new CountDownLatch(1), Duration.ZERO))
      .isInstanceOf(TimeoutError.class)
      .hasMessageContaining("Latch count 1");
    CountDownLatch release = new CountDownLatch(1);
    Thread thread = new Thread(() -> {
      try {
        release.await();
      } catch (InterruptedException ignore) { }
    }, "blocked");
    thread.start();
    try {
      assertThatCode(() -> Await.joinThread(thread, Duration.ofMillis(1)))
        .isInstanceOf(TimeoutError.class)
        .hasMessageContaining("blocked");
    } finally {
      release.countDown();
      thread.join();
    }
  }

}
