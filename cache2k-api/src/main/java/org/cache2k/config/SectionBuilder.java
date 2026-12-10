// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.config;

/**
 * Supports adding configuration sections via the builder pattern.
 * Sections are added via {@link org.cache2k.Cache2kBuilder#with}
 *
 * @author Jens Wilke
 */
public interface SectionBuilder
  <SELF extends SectionBuilder<SELF, T>,
    T extends ConfigSection<T, SELF>> extends ConfigBuilder<SELF, T> {

}
