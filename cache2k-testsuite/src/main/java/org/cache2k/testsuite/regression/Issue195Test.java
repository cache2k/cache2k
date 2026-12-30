// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.regression;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

/**
 * @author Jens Wilke
 */
public class Issue195Test {

  public static class AutoRefreshPolicy<K, V, T> implements RefreshAheadPolicy<K, V, T> {

    @Override
    public long refreshAheadTime(RefreshContext<K, V, T> ctx) {
      return ctx.getExpiryTime();
    }

    @Override
    public int minimumAccessCount(RefreshContext<K, V, T> ctx, long refreshTime) {
      return 0;
    }
  }

  public void refresh() throws InterruptedException {
    Cache<String, LocalDateTime> TIME_CACHE = new Cache2kBuilder<String, LocalDateTime>() {
    }.refreshAheadPolicy(new AutoRefreshPolicy<>())
      .expireAfterWrite(1, TimeUnit.SECONDS)
      .timerLag(Duration.ofMillis(300))
      .loader((key) -> LocalDateTime.now())
      .build();
    for (int i = 1; i <= 100000; i++) {
      final LocalDateTime now = LocalDateTime.now();
      final LocalDateTime cacheTime = TIME_CACHE.get("");
      if (cacheTime.plusSeconds(3).isBefore(now)) {
        System.err.println(now + ",refresh error," + cacheTime);
      }
      Thread.sleep(100);
    }
    System.out.println(LocalDateTime.now() + ",refresh done");
  }

}
