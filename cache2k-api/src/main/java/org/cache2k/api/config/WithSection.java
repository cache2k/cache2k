// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

/**
 * Supplier for a customization that has its own config section.
 *
 * @author Jens Wilke
 */
public interface WithSection
    <CFG extends ConfigSection<CFG, B>,
    B extends SectionBuilder<B, CFG>> {

  Class<CFG> getConfigClass();

}
