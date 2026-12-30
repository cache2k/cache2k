// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.junit.jupiter.api.Test;

import static java.lang.Thread.sleep;
import static java.util.concurrent.TimeUnit.MINUTES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.Cache2kBuilder.forUnknownTypes;

/**
 * @author Jens Wilke
 */
public class ThreadShutdownIT {

  /*
   * This needs to be first for the other test
   */
  static {
    CacheManagerInitTest.setupOtherDefaultManagerName();
  }

  int countThreads() {
    int cache2kThreadCount = 0;
    Thread[] threads = new Thread[Thread.activeCount() * 10];
    int count = Thread.enumerate(threads);
    for (int i = 0; i < count; i++) {
      if (threads[i].getName().contains("cache2k")) {
        cache2kThreadCount++;
      }
    }
    return cache2kThreadCount;
  }

  @Test
  public void testWithExpiry() throws InterruptedException {
    Cache cache = forUnknownTypes().expireAfterWrite(5, MINUTES).build();
    cache.put(1, 3);
    assertThat(countThreads() > 0).isTrue();
    cache.close();
    if (countThreads() > 0) {
      // we might still see the threads even if stopped. Wait a bit.
      sleep(5000);
      assertThat(countThreads())
        .as("all threads terminate")
        .isEqualTo(0);
    }
  }

}
