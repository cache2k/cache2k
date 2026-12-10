// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
public class TaskSuccessGuardianTest {

  @Test
  public void immediateTimeout() {
    TaskSuccessGuardian guard = new TaskSuccessGuardian(Duration.ZERO);
    assertThatCode(() -> guard.awaitCompletionAndAssertSuccess()).isInstanceOf(TimeoutError.class);
  }

  @Test
  public void expectException() {
    TaskSuccessGuardian guard = new TaskSuccessGuardian();
    guard.executeGuarded(() -> { throw new ExpectedException(); });
    assertThatCode(() -> guard.awaitCompletionAndAssertSuccess())
      .isInstanceOf(AssertionError.class);
  }

  @Test
  public void expectSuccess() {
    TaskSuccessGuardian guard = new TaskSuccessGuardian();
    AtomicBoolean executed = new AtomicBoolean();
    guard.executeGuarded(() -> { executed.set(true); });
    guard.awaitCompletionAndAssertSuccess();
    assertThat(executed).isTrue();
  }

}
