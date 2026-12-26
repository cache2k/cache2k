// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

/**
 * Zipfian distributed numbers from 0 to {@code n - 1}, 0 the most frequent, with the skew
 * {@value #THETA} like YCSB. The algorithm is from "Quickly Generating Billion-Record Synthetic
 * Databases", Jim Gray et al., SIGMOD 1994, as in the YCSB {@code ZipfianGenerator}. The random
 * numbers come from xorshift64 (Marsaglia, shifts 13, 7, 17), so a sequence depends only on the
 * seed. Not thread safe, one instance per thread.
 */
public final class ZipfianKeyIndex {

  public static final double THETA = 0.99;

  private final long n;
  private final double alpha;
  private final double zetan;
  private final double eta;
  private final double half;
  private long x;

  /**
   * @param n number of distinct values
   * @param zetan {@link #zeta(long)} of {@code n}, computed once and shared, it is a sum over n
   * @param seed seed of the random numbers, not 0
   */
  public ZipfianKeyIndex(long n, double zetan, long seed) {
    if (seed == 0) {
      throw new IllegalArgumentException("seed must not be 0");
    }
    this.n = n;
    this.zetan = zetan;
    alpha = 1.0 / (1.0 - THETA);
    eta = (1 - Math.pow(2.0 / n, 1 - THETA)) / (1 - zeta(2) / zetan);
    half = 1.0 + Math.pow(0.5, THETA);
    x = seed;
  }

  /** The normalisation constant of the distribution: sum of {@code 1 / i^theta} for 1 to n */
  public static double zeta(long n) {
    double sum = 0;
    for (long i = 1; i <= n; i++) {
      sum += 1 / Math.pow(i, THETA);
    }
    return sum;
  }

  public int next() {
    double uz = nextDouble() * zetan;
    if (uz < 1.0) {
      return 0;
    }
    if (uz < half) {
      return 1;
    }
    return (int) (n * Math.pow(eta * (uz / zetan) - eta + 1, alpha));
  }

  /** Uniform in [0, 1) from the upper 53 bits of xorshift64 */
  private double nextDouble() {
    long v = x;
    v ^= v << 13;
    v ^= v >>> 7;
    v ^= v << 17;
    x = v;
    return (v >>> 11) * 0x1.0p-53;
  }

}
