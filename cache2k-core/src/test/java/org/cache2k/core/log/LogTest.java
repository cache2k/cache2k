// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.log;

import org.cache2k.test.util.ExpectedException;
import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test log abstraction log adapters. In module test-init is another test for
 * a SPI implementation of LogFactory
 *
 * @author Jens Wilke
 * @see Log
 */
public class LogTest {

  @Test
  public void julAdapter() {
    java.util.logging.Logger logger = java.util.logging.Logger.getLogger(this.getClass().getName());
    StringBuilder buf = new StringBuilder();
    logger.setFilter(record -> {
      buf.append(record.getLevel().getName()).append('=').append(record.getMessage()).append(',');
      return false;
    });
    Log log = new Log.JdkLogger(logger);
    assertThat(log.isDebugEnabled()).isFalse();
    assertThat(log.isInfoEnabled()).isTrue();
    Exception ex = new ExpectedException();
    log.debug("debug");
    log.debug("debug", ex);
    log.info("info");
    log.info("info", ex);
    log.warn("warn");
    log.warn("warn", ex);
    assertThat(buf.toString()).isEqualTo("INFO=info,INFO=info,WARNING=warn,WARNING=warn,");
  }

  @Test
  public void suppressionCounter() {
    Log.SuppressionCounter log = new Log.SuppressionCounter();
    assertThat(log.isDebugEnabled()).isTrue();
    assertThat(log.isInfoEnabled()).isTrue();
    Exception ex = new ExpectedException();
    log.debug("debug");
    log.debug("debug", ex);
    log.info("info");
    log.info("info", ex);
    log.warn("warn");
    log.warn("warn", ex);
    assertThat(log.getWarnCount()).isEqualTo(2);
    assertThat(log.getDebugCount()).isEqualTo(2);
    assertThat(log.getInfoCount()).isEqualTo(2);
  }

}
