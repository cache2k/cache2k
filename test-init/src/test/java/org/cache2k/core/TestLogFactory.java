// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.log.Log;
import org.cache2k.core.log.LogFactory;

/**
 * @author Jens Wilke
 */
public class TestLogFactory implements LogFactory {

  private static final Log.SuppressionCounter singleCounter = new Log.SuppressionCounter();

  @Override
  public Log getLog(String s) {
    return singleCounter;
  }

}
