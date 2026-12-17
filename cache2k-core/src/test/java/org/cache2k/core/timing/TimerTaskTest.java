// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * States of a {@link TimerTask} in the timer lists.
 */
@Category(FastTests.class)
public class TimerTaskTest {

  @Test
  public void states() {
    TimerTask task = new TimerTask() {
      @Override
      protected void action() { }
    };
    assertThat(task.getState()).isEqualTo("unscheduled");
    assertThat(task.isScheduled()).isFalse();
    task.time = 4711;
    TimerTask sentinel = new TimerTask.Sentinel();
    sentinel.insert(task);
    assertThat(task.getState()).isEqualTo("scheduled");
    assertThat(task.isScheduled()).isTrue();
    assertThat(task.isExecuted()).isFalse();
    assertThat(task.cancel()).isTrue();
    assertThat(task.getState()).isEqualTo("cancelled");
    assertThat(task.isScheduled()).isFalse();
    assertThat(task.isExecuted()).isFalse();
    assertThat(task.cancel()).as("already cancelled").isFalse();
    task.markForImmediateExecution();
    assertThat(task.isExecuted()).isTrue();
    assertThat(task.getState()).isEqualTo("executed");
    assertThat(task.toString()).contains("executed");
  }

}
