// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.ThreadParams;

/**
 * Random numbers for the keys, one generator per benchmark thread: xorshift32 (Marsaglia,
 * shifts 13, 17, 5), seeded from the JMH thread index. Defined here and not taken from the
 * JDK, so the benchmark does not change with the implementation of
 * {@code ThreadLocalRandom}, and each thread gets the same sequence in every run.
 */
@State(Scope.Thread)
public class RandomKeyIndex {

  private int x;

  @Setup
  public void setup(ThreadParams params) {
    x = seed(params.getThreadIndex());
  }

  /** A seed that is never 0, different for each thread index */
  static int seed(int threadIndex) {
    int s = (threadIndex + 1) * 0x9E3779B9;
    return s == 0 ? 1 : s;
  }

  /**
   * A random index from 0 to {@code bound - 1}, by multiply and shift instead of a division
   * (Lemire), from the 32 bits of {@link #next()}. The bias for a bound that is no power of
   * two is below {@code bound / 2^32}.
   */
  public int nextIndex(int bound) {
    return (int) (((next() & 0xFFFFFFFFL) * bound) >>> 32);
  }

  /** The next random number, never 0 */
  public int next() {
    int v = x;
    v ^= v << 13;
    v ^= v >>> 17;
    v ^= v << 5;
    return x = v;
  }

}
