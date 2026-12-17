// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

/**
 * Converts an unsigned long value to a 16 bit floating point number and back.
 * Used to store a compact representation of the calculated weight in the
 * cache entry.
 *
 * @author Jens Wilke
 */
public class IntegerTo16BitFloatingPoint {

  private static final int FRACTION_BITS = 10;

  public static int compress(int v) {
    if (v <= 0) {
      if (v == 0) {
        return 0;
      }
      throw new IllegalArgumentException("weight must be positive");
    }
    int exp = (32 - FRACTION_BITS) - Integer.numberOfLeadingZeros(v);
    if (exp < 0) {
      assert v < (1 << FRACTION_BITS);
      return v;
    }
    return (exp << FRACTION_BITS) | (v >> exp);
  }

  public static int expand(int v) {
    int exp = (v >> FRACTION_BITS);
    return (v & ((1 << FRACTION_BITS) - 1)) << exp;
  }

}
