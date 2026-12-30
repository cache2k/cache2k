// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.api.CacheClosedException;
import org.cache2k.api.CacheManager;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.CustomizationSupplier;
import org.cache2k.core.Entry;
import org.cache2k.core.ObjKeyEntry;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.api.operation.Scheduler;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.Executor;

import static java.util.concurrent.TimeUnit.MINUTES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.cache2k.api.Cache2kBuilder.forUnknownTypes;

/**
 * Paths of the timer that concurrent tests reach only by chance, when a timer event races with
 * closing the cache or with a cancel. Covered here deterministically, so the coverage does not
 * depend on timing.
 */
@SuppressWarnings({"unchecked", "rawtypes"})
@Category(FastTests.class)
public class TimerEventRaceTest {

  /**
   * A timer event for a cache that is closed concurrently is ignored.
   */
  @Test
  public void timerEventOnClosedCacheIsIgnored() {
    Tasks task = new Tasks.ExpireTimerTask().to(new Listener(new CacheClosedException()),
      new ObjKeyEntry(), 1);
    task.markForImmediateExecution();
    task.run();
    assertThat(task.isExecuted()).isTrue();
  }

  /**
   * Any other exception in a timer event is propagated with the cache name.
   */
  @Test
  public void exceptionInTimerEventIsPropagated() {
    IllegalStateException failure = new IllegalStateException("test");
    Tasks task = new Tasks.RefreshTimerTask().to(new Listener(failure), new ObjKeyEntry(), 1);
    task.markForImmediateExecution();
    assertThatThrownBy(task::run)
      .hasMessageContaining("cache: timerTest")
      .hasCause(failure);
  }

  /**
   * Scheduling a task that is scheduled already is ignored. Happens when a timer is not
   * cancelled with the entry lock.
   */
  @Test
  public void scheduleTaskTwiceIsIgnored() {
    TimerTest.MyClock clock = new TimerTest.MyClock(1000);
    StaticTiming timing = (StaticTiming) Timing.of(buildContext(clock,
      forUnknownTypes().expireAfterWrite(5, MINUTES).config()));
    Entry e = new ObjKeyEntry();
    long time = 1000 + MINUTES.toMillis(1);
    synchronized (e) {
      e.setTask(new Tasks.ExpireTimerTask().to(new Listener(null), e, 1));
      timing.scheduleTask(time, e);
      timing.scheduleTask(time, e);
      assertThat(e.getTask().isScheduled()).isTrue();
    }
  }

  private static <K, V> InternalCacheBuildContext<K, V> buildContext(
    TimerTest.MyClock clock, Cache2kConfig<K, V> cfg) {
    return new InternalCacheBuildContext<K, V>() {
      @Override
      public TimeReference getTimeReference() { return clock; }

      @Override
      public Cache2kConfig<K, V> getConfig() { return cfg; }

      @Override
      public CacheManager getCacheManager() { return null; }

      @Override
      public Executor getExecutor() { return null; }

      @Override
      public String getName() { return "timerTest"; }

      @Override
      public <T> T createCustomization(CustomizationSupplier<T> supplier) { return null; }

      @Override
      public Scheduler createScheduler() { return clock; }
    };
  }

  /**
   * Throws the given exception for every timer event.
   */
  static class Listener implements TimerEventListener {

    private final RuntimeException exception;

    Listener(RuntimeException exception) {
      this.exception = exception;
    }

    @Override
    public String getName() { return "timerTest"; }

    @Override
    public void timerEventExpireEntry(Entry e, Object task) { throw exception; }

    @Override
    public void timerEventRefresh(Entry e, Object task) { throw exception; }

  }

}
