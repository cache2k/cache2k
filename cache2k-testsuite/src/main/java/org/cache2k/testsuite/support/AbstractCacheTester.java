// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.support;

import org.cache2k.pinpoint.clock.PinpointClock;
import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.ForwardingCache;
import org.cache2k.api.operation.CacheControl;
import org.cache2k.api.operation.CacheStatistics;
import org.cache2k.api.operation.Scheduler;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.pinpoint.Await;
import org.cache2k.pinpoint.CaughtInterruptedExceptionError;
import org.cache2k.pinpoint.TimeBox;
import org.cache2k.pinpoint.TimeoutError;
import org.cache2k.pinpoint.UnexpectedExceptionError;
import org.cache2k.testing.SimulatedClock;
import org.junit.jupiter.api.AfterEach;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * @author Jens Wilke
 */
public class AbstractCacheTester<K, V> extends ForwardingCache<K, V>
  implements ExtendedCache<K, V>, CommonValues, SetupFragments {

  static final boolean DEBUG_TIMING = false;

  private TimeReference clock = TimeReference.DEFAULT;
  /** The same time as {@link #clock}, for the test to wait on */
  private PinpointClock testClock = PinpointClock.REAL;
  private Cache<K, V> createdCache;
  /** Provides alternative cache interface, with out any decorations */
  public final Cache<K, V> cache = new ForwardingCache<K, V>() {
    @Override
    protected Cache<K, V> delegate() {
      if (createdCache == null) {
        throw new NullPointerException("Cache needs to be created");
      }
      return createdCache;
    }
  };
  public final DataType<K> keys;
  public final DataType<V> values;
  public final K k0;
  public final K k1;
  public final K k2;
  public final V v0;
  public final V v1;
  public final V v2;

  public AbstractCacheTester() {
    TestContext<K, V> ctx = provideTestContext();
    keys = ctx.getKeys();
    values = ctx.getValues();
    k0 = keys.getValue0();
    k1 = keys.getValue1();
    k2 = keys.getValue2();
    v0 = values.getValue0();
    v1 = values.getValue1();
    v2 = values.getValue2();
  }

  @SuppressWarnings("unchecked")
  protected TestContext<K, V> provideTestContext() {
    return (TestContext<K, V>) TestContext.DEFAULT;
  }

  protected Cache2kBuilder<K, V> provideBuilder() {
    return provideDefaultBuilder();
  }

  private Cache2kBuilder<K, V> provideDefaultBuilder() {
    Cache2kBuilder<K, V> b = Cache2kBuilder.forUnknownTypes()
      .keyType(keys.getCacheType())
      .valueType(values.getCacheType());
    if (clock != TimeReference.DEFAULT) {
      b.timeReference(clock);
      if (clock instanceof Scheduler) {
        b.scheduler((Scheduler) clock);
      }
    }
    return b;
  }

  /**
   * Builder with a {@link SimulatedClock} as time reference and scheduler. The executors
   * are wrapped, so the clock waits for running tasks before advancing the time.
   * For use in {@link #provideBuilder()} by tests that need a simulated clock.
   */
  protected Cache2kBuilder<K, V> provideBuilderWithSimulatedClock() {
    SimulatedClock clock = new SimulatedClock(true, 100000);
    setClock(clock);
    return provideDefaultBuilder()
      .executor(clock.wrapExecutor(ForkJoinPool.commonPool()))
      .loaderExecutor(clock.wrapExecutor(ForkJoinPool.commonPool()));
  }

  @Override
  protected Cache<K, V> delegate() {
    return createdCache;
  }

  protected void init() {
    init(b -> {});
  }

  protected void init(Consumer<Cache2kBuilder<K, V>> consumer) {
    Cache2kBuilder<K, V> builder = provideBuilder();
    consumer.accept(builder);
    init(builder);
  }

  protected void init(Cache2kBuilder<K, V> builder) {
    createdCache = builder.build();
  }

  protected void setClock(SimulatedClock clock) {
    assert createdCache == null;
    this.clock = clock;
    this.testClock = clock;
  }

  public TimeReference clock() { return clock; }

  public long now() {
    return clock.ticks();
  }

  public void sleep(Duration duration) {
    sleep(clock().toTicks(duration));
  }

  public void sleep(long ticks) {
    try {
      testClock.sleep(ticks);
    } catch (InterruptedException e) {
      throw new CaughtInterruptedExceptionError(e);
    }
    if (DEBUG_TIMING) {
      stamp("sleep " + ticks + " ticks");
    }
  }

  public void stamp(String desc) {
    if (DEBUG_TIMING) {
      System.err.println(now() + ", realtime: " + LocalDateTime.now() + ": " + desc);
    }
  }

  public TimeBox within(long ticks) {
    return new TimeBox(testClock, ticks);
  }

  public void await(String description, Supplier<Boolean> condition) {
    new Await(() -> testClock.sleep(0)).await(description, condition);
    if (DEBUG_TIMING) {
      stamp("await for: " + description);
    }
  }

  public void await(Supplier<Boolean> condition) {
    await(null, condition);
  }

  @AfterEach
  public void autoCleanUp() {
    if (createdCache != null) {
      createdCache.close();
    }
    createdCache = null;
  }

  public CacheControl control() {
    return CacheControl.of(this);
  }

  public CacheStatistics stats() { return control().sampleStatistics(); }

  public void waitFor(CompletableFuture<?> future) {
    try {
      future.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
    } catch (TimeoutException ex) {
      throw new TimeoutError(Duration.ofMillis(TIMEOUT_MILLIS));
    } catch (InterruptedException e) {
      throw new CaughtInterruptedExceptionError(e);
    } catch (ExecutionException e) {
      throw new UnexpectedExceptionError(e);
    }
  }

  /**
   * Make sure the entry is not locked any more by a parallel task
   */
  public void waitForEntryOperationCompleted(K k) {
    invoke(k, entry -> entry.lock());
  }

}
