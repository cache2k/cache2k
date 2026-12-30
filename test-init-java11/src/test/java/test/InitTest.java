// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package test;

import org.cache2k.api.Cache2kBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.Cache2kBuilder.forUnknownTypes;

import org.cache2k.core.log.Log;
import org.junit.jupiter.api.Test;

/**
 * @author Jens Wilke
 */
public class InitTest {

  @Test
  public void config() {
    Cache2kBuilder<?, ?> b = forUnknownTypes();
    b.name("testCache");
    b.build();
    assertThat(b.config().getEntryCapacity()).isEqualTo(1802);
  }

  @Test
  public void slf4jInUse() {
    Log l = Log.getLog(InitTest.class);
    assertThat(l).isInstanceOf(Log.Slf4jLogger.class);
  }

}
