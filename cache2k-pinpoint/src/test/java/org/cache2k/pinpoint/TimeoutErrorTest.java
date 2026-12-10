// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class TimeoutErrorTest {

  @Test
  public void withNanos() {
    assertThat(new TimeoutError(Duration.ofNanos(123)).toString()).contains("0 seconds");
  }

  @Test
  public void withSeconds() {
    assertThat(new TimeoutError(Duration.ofSeconds(123)).toString()).contains("123 seconds");
  }

  @Test
  public void withMinutes() {
    assertThat(new TimeoutError(Duration.ofSeconds(120)).toString()).contains("2 minutes");
  }

}
