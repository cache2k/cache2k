package org.cache2k.testsuite.regression;

/*-
 * #%L
 * cache2k testsuite on public API
 * %%
 * Copyright (C) 2000 - 2022 headissue GmbH, Munich
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.expiry.RefreshAheadPolicy;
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
