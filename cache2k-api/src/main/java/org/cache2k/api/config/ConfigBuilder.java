// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

/**
 * @author Jens Wilke
 */
public interface ConfigBuilder
  <SELF extends ConfigBuilder<SELF, T>, T extends ConfigBean<T, SELF>> {

  T config();

}
