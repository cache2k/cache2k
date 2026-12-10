// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

/**
 * Common interface for parts with a source location.
 *
 * @author Jens Wilke
 */
public interface SourceLocation {

  /**
   * File name or URL of the (configuration) source
   */
  String getSource();

  /**
   * Line number of the configuration source
   */
  int getLineNumber();

}
