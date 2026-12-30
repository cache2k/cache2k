// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.internal;

import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class CommonMetricsTest {

  @Test
  public void coverage() {
    CommonMetrics.BlackHole update = new CommonMetrics.BlackHole();
    update.timerEvent();
    update.explicitLoad(123);
    update.refresh(123);
    update.loadException();
    update.suppressedException();
    update.refreshedHit();
    update.refreshRejected();
    update.goneSpin();
    assertThat(update.getLoadTicks()).isEqualTo(0);
  }

}
