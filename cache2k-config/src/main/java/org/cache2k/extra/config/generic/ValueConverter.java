// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

/**
 * Parse and convert a string to an object.
 *
 * @author Jens Wilke
 */
public interface ValueConverter<T> {

  T parse(String v) throws Exception;

}
