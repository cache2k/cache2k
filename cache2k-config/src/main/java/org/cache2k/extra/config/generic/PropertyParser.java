// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

/**
 * Knows how to parse and convert string values to the target object type.
 *
 * @author Jens Wilke
 */
public interface PropertyParser {

  Object parse(Class<?> targetType, String value) throws Exception;

}
