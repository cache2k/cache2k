// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.testing.category.StorageTests;
import org.junit.experimental.categories.Category;
import org.junit.runners.Parameterized;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * @author Jens Wilke
 */
@Category({StorageTests.class})
public class StorageStressIT extends StressIT {

  @Parameterized.Parameters
  public static Collection<Object[]> data() {
    List<Pars.Builder> _parameters = Arrays.asList(
 //       pars().implementation(LruCache.class).threadCount(1).iterations(12).operationsPerStep(75).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3()).resultHash(ITERATIONS_FACTOR == 1 ? "1una4s4" : null),
  //      pars().implementation(LruCache.class).threadCount(7).iterations(22).operationsPerStep(234).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3()),
   //     pars().implementation(ClockProPlusCache.class).threadCount(77).iterations(22).operationsPerStep(234).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3()));
          pars().threadCount(1).iterations(12).operationsPerStep(75).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3()).resultHash(ITERATIONS_FACTOR == 1 ? "1una4s4" : null),
          pars().threadCount(7).iterations(22).operationsPerStep(234).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3()),
          pars().threadCount(77).iterations(22).operationsPerStep(234).keyRange(555).cacheSize(1000).heapSize(123).persistence(true).factory(new OperationFacotry3()));
    return buildParameterCollection(_parameters);
  }

  public StorageStressIT(Pars p) {
    super(p);
  }
}
