// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.util;

import org.cache2k.pinpoint.TimeBox;
import org.junit.Test;

import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class TimeBoxTest {

  @Test
  public void testException() {
    long startTime = 1000;
    int offset = TimeZone.getDefault().getOffset(startTime);
    String msg =
      new TimeBox.PropagateAssertionError(1000 - offset, 400, new RuntimeException())
        .toString();
    assertThat(msg).contains("Thu Jan 01 00:00:01");
  }

}
