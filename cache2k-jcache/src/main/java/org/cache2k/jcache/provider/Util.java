// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

/**
 * @author Jens Wilke
 */
public class Util {

  public static <T> T checkKey(T value) {
    return requireNonNull(value, "cache key");
  }

  public static <T> T checkValue(T value) {
    return requireNonNull(value, "cache value");
  }

  public static <T> T requireNonNull(T value, String parameter) {
    if (value == null) {
      throw new NullPointerException("null not allowed for: " + parameter);
    }
    return value;
  }

}
