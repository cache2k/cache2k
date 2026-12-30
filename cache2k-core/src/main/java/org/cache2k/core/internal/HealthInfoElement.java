// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.internal;

/**
 * Describes a single problem of a cache, for example a bad hash quality.
 * A collection of these element comprise the complete health information.
 *
 * @author Jens Wilke
 */
public interface HealthInfoElement {

  String WARNING = "WARNING";
  String FAILURE = "FAILURE";

  /**
   * Compact unique id of the message.
   */
  String getId();

  /**
   * Text message describing the problem.
   */
  String getMessage();

  /**
   * Either {@link #WARNING} or {@link #FAILURE}
   */
  String getLevel();

  /**
   * Cache reporting the trouble.
   */
  InternalCache getCache();

}
