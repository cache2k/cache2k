// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.api.config.ConfigSection;
import org.cache2k.api.config.SectionBuilder;

/**
 * A configuration section that cannot be created from the configuration file, since it has
 * no default constructor.
 */
@SuppressWarnings("rawtypes")
public class NoDefaultConstructorSection implements ConfigSection {

  public NoDefaultConstructorSection(int ignored) { }

  @Override
  public SectionBuilder builder() {
    throw new UnsupportedOperationException();
  }

}
