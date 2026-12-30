// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core.expiry;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Before;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.atomic.AtomicInteger;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.test.core.StaticUtil.enforceWiredCache;

/**
 * A refresh ahead policy requires an access, an entry that was not accessed is not
 * refreshed and expires at its expiry time. Runs with the simulated clock.
 *
 * @see org.cache2k.core.operation.Operations#refresh
 */
@Category(FastTests.class)
public class RefreshAheadNotAccessedTest extends TestingBase {

  private static final long EXPIRY_MILLIS = 10_000;

  private final AtomicInteger loads = new AtomicInteger();

  @Before
  public void setUp() {
    enableFastClock();
  }

  /**
   * The refresh time is before the expiry time: the entry is kept until it expires.
   */
  @Test
  public void refreshBeforeExpiry_keptUntilExpiry() {
    check(false, false);
  }

  @Test
  public void refreshBeforeExpiry_keptUntilExpiry_wired() {
    check(false, true);
  }

  /**
   * The refresh time is the expiry time, the entry expires at once.
   */
  @Test
  public void refreshAtExpiry_expires() {
    check(true, false);
  }

  @Test
  public void refreshAtExpiry_expires_wired() {
    check(true, true);
  }

  private void check(boolean refreshAtExpiry, boolean wired) {
    long refreshBeforeExpiry = refreshAtExpiry ? 0 : EXPIRY_MILLIS / 2;
    Cache2kBuilder<Integer, Integer> b = builder()
      .expireAfterWrite(EXPIRY_MILLIS, MILLISECONDS)
      .refreshAheadPolicy(new RefreshAheadPolicy<Integer, Integer, Object>() {
        @Override
        public long refreshAheadTime(RefreshContext<Integer, Integer, Object> ctx) {
          return ctx.getExpiryTime() - refreshBeforeExpiry;
        }

        @Override
        public int minimumAccessCount(RefreshContext<Integer, Integer, Object> ctx,
                                      long refreshTime) {
          return 1;
        }
      })
      .loader(key -> {
        loads.incrementAndGet();
        return key;
      });
    if (wired) {
      enforceWiredCache(b);
    }
    Cache<Integer, Integer> c = b.build();
    long t0 = ticks();
    assertThat(c.get(1)).isEqualTo(1);
    if (!refreshAtExpiry) {
      sleep(EXPIRY_MILLIS * 3 / 4);
      await("refresh time passed, no refresh",
        () -> getInfo().getTimerEventCount() >= 1);
      if (ticks() < t0 + EXPIRY_MILLIS) {
        assertThat(c.containsKey(1)).as("kept until expiry").isTrue();
      }
    }
    await("expired", () -> !c.containsKey(1));
    assertThat(loads.get()).as("not refreshed").isEqualTo(1);
    assertThat(getInfo().getRefreshCount()).isEqualTo(0);
  }

}
