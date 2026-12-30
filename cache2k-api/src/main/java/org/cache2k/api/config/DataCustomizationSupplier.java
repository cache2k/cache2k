// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

import org.cache2k.api.DataAwareCustomization;

/**
 * @author Jens Wilke
 */
public interface DataCustomizationSupplier<K, V, T extends DataAwareCustomization<K, V>>
  extends CustomizationSupplier<T> {
}
