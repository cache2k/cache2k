// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

/**
 * A configuration section. Additional sections can be added to the main configuration
 * via {@link Cache2kConfig#getSections()}. Each section might contain sections as well.
 * Each section type is allowed to appear only once in the configuration.
 *
 * @author Jens Wilke
 */
public interface ConfigSection
  <SELF extends ConfigSection<SELF, B>, B extends SectionBuilder<B, SELF>>
  extends ConfigBean<SELF, B> {

  B builder();

}
