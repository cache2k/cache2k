// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.log.Log;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Check that LogFactory provider gets active if present
 *
 * @author Jens Wilke
 */
public class LogFactorySpiTest {

  @Test
  public void checkActive() {
    assertThat(Log.getLog("ignored")).isSameAs(new TestLogFactory().getLog("also ignored"));
  }

}
