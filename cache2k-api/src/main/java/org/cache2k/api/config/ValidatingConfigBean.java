// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

/**
 * Configuration bean that is able to validate itself.
 *
 * @author Jens Wilke
 */
@SuppressWarnings("rawtypes")
public interface ValidatingConfigBean extends ConfigBean {

  /**
   * Check whether the configuration is valid, especially whether mandatory fields
   * are set.
   *
   * @throws IllegalStateException if configuration is not valid
   */
  void validate();

}
