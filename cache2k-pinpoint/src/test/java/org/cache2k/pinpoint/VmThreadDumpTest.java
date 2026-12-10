// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class VmThreadDumpTest {

  @Test
  public void test() {
    String dump = VmThreadDump.generateThreadDump();
    assertThat(dump).contains("Thread \"" + Thread.currentThread().getName() + "\"");
  }

}
