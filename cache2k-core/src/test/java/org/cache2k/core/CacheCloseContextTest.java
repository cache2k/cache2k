// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheException;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.testing.category.FastTests;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The close context collects the exceptions of the close steps and throws the first.
 *
 * @see CacheCloseContext
 */
@Category(FastTests.class)
public class CacheCloseContextTest {

  private Cache<Integer, Integer> cache;
  private CacheCloseContext ctx;

  @Before
  public void setUp() {
    cache = Cache2kBuilder.of(Integer.class, Integer.class)
      .name(getClass().getSimpleName())
      .build();
    ctx = new CacheCloseContext(cache.requestInterface(InternalCache.class));
  }

  @After
  public void tearDown() {
    cache.close();
  }

  @Test
  public void nameAndManager() {
    assertThat(ctx.getName()).isEqualTo(cache.getName());
    assertThat(ctx.getCacheManager()).isSameAs(cache.getCacheManager());
  }

  @Test
  public void noException() {
    ctx.run(() -> { });
    ctx.closeCustomization(new Object(), "notCloseable");
    ctx.throwIfFailed();
  }

  /**
   * All steps run, the first exception is thrown, the others are suppressed.
   */
  @Test
  public void firstThrownOthersSuppressed() {
    IllegalStateException first = new IllegalStateException();
    LinkageError second = new LinkageError();
    boolean[] lastRun = {false};
    ctx.run(() -> { throw first; });
    ctx.run(() -> { throw second; });
    ctx.run(() -> lastRun[0] = true);
    assertThat(lastRun[0]).isTrue();
    assertThatThrownBy(ctx::throwIfFailed)
      .isSameAs(first)
      .satisfies(ex -> assertThat(ex.getSuppressed()).containsExactly(second));
  }

  @Test
  public void error() {
    LinkageError error = new LinkageError();
    ctx.run(() -> { throw error; });
    assertThatThrownBy(ctx::throwIfFailed).isSameAs(error);
  }

  /**
   * A checked exception, thrown sneaky by a close step, is wrapped.
   */
  @Test
  public void checkedException() {
    IOException exception = new IOException();
    ctx.run(() -> sneakyThrow(exception));
    assertThatThrownBy(ctx::throwIfFailed)
      .isInstanceOf(CacheException.class)
      .hasMessageContaining(cache.getName())
      .hasCause(exception);
  }

  @SuppressWarnings("unchecked")
  private static <T extends Throwable> void sneakyThrow(Throwable t) throws T {
    throw (T) t;
  }

}
