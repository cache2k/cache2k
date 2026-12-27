// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.lincheck;

import org.jetbrains.lincheck.datastructures.IntGen;
import org.jetbrains.lincheck.datastructures.ModelCheckingOptions;
import org.jetbrains.lincheck.datastructures.Operation;
import org.jetbrains.lincheck.datastructures.Param;
import org.jetbrains.lincheck.datastructures.StressOptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The operations Lincheck runs, on the cache of a subclass, and on {@link MapModel} as the
 * sequential specification. The annotated methods are abstract: Lincheck finds them here and
 * the call dispatches to the subclass. Few keys and values, so the threads collide.
 */
@Param(name = "key", gen = IntGen.class, conf = "1:4")
@Param(name = "value", gen = IntGen.class, conf = "1:3")
public abstract class MapOperations {

  @Operation
  public abstract Integer peek(@Param(name = "key") int key);

  @Operation
  public abstract boolean containsKey(@Param(name = "key") int key);

  @Operation
  public abstract void put(@Param(name = "key") int key, @Param(name = "value") int value);

  @Operation
  public abstract boolean putIfAbsent(@Param(name = "key") int key,
                                      @Param(name = "value") int value);

  @Operation
  public abstract Integer peekAndPut(@Param(name = "key") int key,
                                     @Param(name = "value") int value);

  @Operation
  public abstract boolean replace(@Param(name = "key") int key, @Param(name = "value") int value);

  @Operation
  public abstract boolean replaceIfEquals(@Param(name = "key") int key,
                                          @Param(name = "value") int oldValue,
                                          @Param(name = "value") int newValue);

  @Operation
  public abstract void remove(@Param(name = "key") int key);

  @Operation
  public abstract boolean containsAndRemove(@Param(name = "key") int key);

  @Operation
  public abstract Integer computeIfAbsent(@Param(name = "key") int key,
                                          @Param(name = "value") int value);

  /** Increments the value, starts with 1, returns the new value. */
  @Operation
  public abstract Integer increment(@Param(name = "key") int key);

  @Test
  public void stressTest() {
    new StressOptions()
      .sequentialSpecification(MapModel.class)
      .threads(3)
      .actorsPerThread(3)
      .iterations(100)
      .invocationsPerIteration(2000)
      .check(getClass());
  }

  /** Runs in its own failsafe execution, without the assertions of cache2k, see the pom. */
  @Tag("model-checking")
  @Test
  public void modelCheckingTest() {
    new ModelCheckingOptions()
      .sequentialSpecification(MapModel.class)
      // a loop longer than the bound counts as a livelock, growing the segments of the hash
      // table runs over all its slots
      .loopBound(10_000)
      .threads(3)
      .actorsPerThread(3)
      .iterations(100)
      // the invocations are interleavings here: most scenarios have few and end early, a few
      // have many, at about 20 ms each
      .invocationsPerIteration(500)
      .check(getClass());
  }

}
