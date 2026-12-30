// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.api.CacheManager;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CustomizationSupplier;
import org.cache2k.api.CacheClosedException;
import org.cache2k.api.operation.Scheduler;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Checks that actual scheduler threads are stopped and restarted.
 *
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class DefaultSchedulerProviderTest {

  private MyBuildContext ctx() {
    return new MyBuildContext();
  }

  /**
   * Immediate execute.
   */
  @Test
  public void immediateExecute() throws Exception {
    DefaultSchedulerProvider provider = new DefaultSchedulerProvider();
    Scheduler s1 = provider.supply(ctx());
    s1.schedule(() -> { }, 0);
    s1.schedule(() -> { }, -2);
  }
  /**
   * The effective scheduler is only closed after all executors are closed.
   */
  @Test
  public void createAndClose() throws Exception {
    DefaultSchedulerProvider provider = new DefaultSchedulerProvider();
    Scheduler s1 = provider.supply(ctx());
    Scheduler s2 = provider.supply(ctx());
    s1.schedule(() -> { }, 123);
    s2.schedule(() -> { }, 123);
    ((AutoCloseable) s1).close();
    s1.schedule(() -> { }, 123);
    s2.schedule(() -> { }, 123);
    ((AutoCloseable) s2).close();
    assertThatCode(() -> s1.schedule(() -> { }, 123)
    ).isInstanceOf(RejectedExecutionException.class);
  }

  @Test
  public void doubleClose() throws Exception {
    DefaultSchedulerProvider provider = new DefaultSchedulerProvider();
    Scheduler s1 = provider.supply(ctx());
    s1.schedule(() -> { }, 123);
    ((AutoCloseable) s1).close();
    ((AutoCloseable) s1).close();
  }

  @Test
  public void closeAndCreate() throws Exception {
    DefaultSchedulerProvider provider = new DefaultSchedulerProvider();
    Scheduler s1 = provider.supply(ctx());
    s1.schedule(() -> { }, 123);
    ((AutoCloseable) s1).close();
    s1 = provider.supply(ctx());
    s1.schedule(() -> { }, 123);
  }

  @SuppressWarnings("rawtypes")
  static class MyBuildContext implements CacheBuildContext {
    @Override
    public CacheManager getCacheManager() {
      return null;
    }

    @Override
    public String getName() {
      return null;
    }

    @Override
    public TimeReference getTimeReference() {
      return null;
    }

    @Override
    public Executor getExecutor() {
      return null;
    }

    @Override
    public Cache2kConfig getConfig() {
      return null;
    }

    @Override
    public Object createCustomization(CustomizationSupplier supplier) {
      return null;
    }
  }

}
