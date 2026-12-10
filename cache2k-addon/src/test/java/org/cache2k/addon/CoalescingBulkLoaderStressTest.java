// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.addon;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.concurrent.TimeUnit;

import static java.util.Arrays.asList;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class CoalescingBulkLoaderStressTest {

  @Test
  public void test() {
    CoalescingBulkLoaderTest.IdentBulkLoader ibl =
      new CoalescingBulkLoaderTest.IdentBulkLoader();
    Cache<Integer, Integer> c =
      Cache2kBuilder.of(Integer.class, Integer.class)
        .bulkLoader((keys, context, callback) -> {
          if (keys.hashCode() % 2 == 0) {
            context.getExecutor().execute(() -> {
              ibl.loadAll(keys, context, callback);
            });
            return;
          }
          ibl.loadAll(keys, context, callback);
        })
        .enableWith(CoalescingBulkLoaderSupport.class, b -> b
          .maxBatchSize(100)
          .maxDelay(2, TimeUnit.MILLISECONDS)
        )
        .entryCapacity(10)
        .build();
    ThreadingStressTester tst = new ThreadingStressTester();
    tst.addTask(3, () -> {
      Random r = new Random();
      for (int i = 0; i < 10; i++) {
        int k = r.nextInt(20);
        assertThat(c.get(k)).isEqualTo(k);
      }
    });
    tst.addTask(() -> {
      Random r = new Random();
      c.loadAll(asList(r.nextInt(20), r.nextInt(20)));
    });
    tst.setDoNotInterrupt(true);
    tst.run();
    c.close();
  }
}
