// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

/**
 * If the configuration bean has additional sub configuration beans, then it implements this
 * interface. Sections are essentially Java beans. The mechanism is intended to allow extension
 * modules to come with an additional configuration, but, at the same time, do not let the
 * core API depends on it.
 *
 * @author Jens Wilke
 * @see org.cache2k.api.Cache2kBuilder#with
 */
public interface ConfigWithSections {

  SectionContainer getSections();

}
