// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.stress;

import org.cache2k.pinpoint.stress.ThreadingStressTester;
import org.cache2k.testsuite.support.AbstractCacheTester;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * @author Jens Wilke
 */
public class IdleScanStressTest<K, V> extends AbstractCacheTester<K, V> {

  @Test
  public void putEvictScan() {
    init(b -> b.idleScanTime(1, TimeUnit.MILLISECONDS));
    ThreadingStressTester tst = new ThreadingStressTester();
    Random random = new Random();
    tst.addTask(2, () -> {
      put(keys.get(random.nextInt(100_000)), v0);
    });
    tst.run();
    // toString() shows heavy activity:
    // idleScanRoundStarted=637, idleScanRoundCompleted=546, idleScanRoundAbort=90,
    // idleEvicted=411752, idleScanPercent=0
  }

  @Test
  public void initClose() {
    ThreadingStressTester tst = new ThreadingStressTester();
    Random random = new Random();
    tst.addTask(1, () -> {
      init(b -> b.idleScanTime(1, TimeUnit.MILLISECONDS));
      for (int i = 0; i < 11; i++) {
        put(keys.get(random.nextInt(100_000)), v0);
      }
      autoCleanUp();
    });
    tst.run();
    // toString() shows heavy activity:
    // idleScanRoundStarted=637, idleScanRoundCompleted=546, idleScanRoundAbort=90,
    // idleEvicted=411752, idleScanPercent=0
  }

}
