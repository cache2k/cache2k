// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint.stress.pairwise;

import org.cache2k.pinpoint.NeverExecutedError;

/**
 * @author Jens Wilke
 */
public interface ActorPair<R1, R2> {

  /**
   * Setup or reset action executed before the actors.
   */
  void setup();

  /**
   * First actor executed concurrently with actor2.
   * Any exceptions are propagated.
   *
   * @return outcome of the actor
   */
  R1 actor1();

  /**
   * Second actor executed concurrently with actor1.
   * Any exceptions are propagated.
   *
   * @return outcome of the actor
   */
  R2 actor2();

  /**
   * The observer can check integrity or invariants of a data structure. It
   * is executed concurrently to the actors. Any exceptions are propagated.
   */
  default void observe() { throw new NeverExecutedError(); }

  /**
   * Checks the outcome after both actors have finished. The method is expected
   * to throw an exception or assertion error in case the result is unexpected.
   *
   * @param r1 outcome of {@link #actor1()}
   * @param r2 outcome of {@link #actor2()}
   */
  void check(R1 r1, R2 r2);

}
