// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

/**
 * Parent for all customizations dealing with cached data.
 *
 * @author Jens Wilke
 */
public interface DataAwareCustomization<K, V>
  extends Customization, DataAware<K, V> {
}
