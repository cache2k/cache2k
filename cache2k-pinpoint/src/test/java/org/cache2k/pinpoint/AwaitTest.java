// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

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

}
