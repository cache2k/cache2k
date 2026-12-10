// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint.stress.pairwise;

/**
 * The two actors will be executed concurrently in tests.
 *
 * @author Jens Wilke
 * @param <R> the result of the actor
 * @see ActorPairSuite
 */
public interface ActorPairSingleType<R> extends ActorPair<R, R> {

  /**
   * Setup or reset action executed before the actors.
   */
  void setup();

  /**
   * First actor executed concurrently with actor2.
   *
   * @return outcome of the actor
   */
  R actor1();

  /**
   * Second actor executed concurrently with actor1.
   *
   * @return outcome of the actor
   */
  R actor2();

  /**
   * Checks the outcome after both actors have finished. The method is expected
   * to throw an exception or assertion error in case the result is unexpected.
   *
   * @param r1 outcome of {@link #actor1()}
   * @param r2 outcome of {@link #actor2()}
   */
  void check(R r1, R r2);

}
