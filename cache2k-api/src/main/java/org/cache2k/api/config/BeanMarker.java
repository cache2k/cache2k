// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

/**
 * Marks the class as bean compatible, meaning, it has a public default constructor
 * and getter and setters for all its properties. A class not be marked cannot be copied,
 * an example is {@link CustomizationReferenceSupplier}.
 *
 * @author Jens Wilke
 */
public interface BeanMarker {
}
