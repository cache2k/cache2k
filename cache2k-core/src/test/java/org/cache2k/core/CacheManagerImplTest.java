// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheException;
import org.cache2k.api.CacheManager;
import org.cache2k.api.io.CacheLoader;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static org.cache2k.core.CacheManagerImpl.eventuallyThrowException;
import static org.cache2k.pinpoint.Await.waitFor;
import static org.cache2k.pinpoint.Await.joinThread;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class CacheManagerImplTest {

  @Test
  public void eventuallyThrowException_empty() {
    List<Throwable> li = new ArrayList<>();
    CacheManagerImpl.eventuallyThrowException(li);
  }

  @Test(expected = CacheException.class)
  public void eventuallyThrowException_normalException() {
    List<Throwable> li = new ArrayList<>();
    li.add(new IllegalArgumentException());
    eventuallyThrowException(li);
    fail("exception expected");
  }

  @Test(expected = CacheInternalError.class)
  public void eventuallyThrowException_error() {
    List<Throwable> li = new ArrayList<>();
    li.add(new LinkageError());
    eventuallyThrowException(li);
    fail("exception expected");
  }

  @Test(expected = CacheInternalError.class)
  public void eventuallyThrowException_ExecutionExceptionWithEWrror() {
    List<Throwable> li = new ArrayList<>();
    li.add(new ExecutionException(new LinkageError()));
    eventuallyThrowException(li);
    fail("exception expected");
  }

  /**
   * An execution exception with an exception as cause is no error.
   */
  @Test(expected = CacheException.class)
  public void eventuallyThrowException_ExecutionExceptionWithException() {
    List<Throwable> li = new ArrayList<>();
    li.add(new ExecutionException(new IllegalArgumentException()));
    eventuallyThrowException(li);
    fail("exception expected");
  }

  /**
   * The message counts the other exceptions, which are added as suppressed.
   */
  @Test
  public void eventuallyThrowException_suppressed() {
    List<Throwable> li = new ArrayList<>();
    IllegalArgumentException first = new IllegalArgumentException();
    IllegalStateException second = new IllegalStateException();
    li.add(first);
    li.add(second);
    assertThatThrownBy(() -> eventuallyThrowException(li))
      .isInstanceOf(CacheException.class)
      .hasMessage("Exception(s) during shutdown (1 more suppressed exceptions)")
      .hasCause(first)
      .satisfies(ex -> assertThat(ex.getSuppressed()).containsExactly(second));
  }

  /**
   * An error is the cause, the other exceptions are suppressed.
   */
  @Test
  public void eventuallyThrowException_errorSuppressed() {
    List<Throwable> li = new ArrayList<>();
    IllegalArgumentException exception = new IllegalArgumentException();
    LinkageError error = new LinkageError();
    li.add(exception);
    li.add(new ExecutionException(error));
    assertThatThrownBy(() -> eventuallyThrowException(li))
      .isInstanceOf(CacheInternalError.class)
      .hasCause(error)
      .satisfies(ex -> assertThat(ex.getSuppressed()).containsExactly(exception));
  }

  @Test(expected = CacheInternalError.class)
  public void eventuallyThrowException_ExceptionAndError() {
    List<Throwable> li = new ArrayList<>();
    li.add(new IllegalArgumentException());
    li.add(new LinkageError());
    eventuallyThrowException(li);
    fail("exception expected");
  }

  /**
   * A manager created by another thread between the unsynchronized lookup and the lock is
   * returned, not created twice. Concurrent tests get there only by chance.
   */
  @Test
  public void getManagerCreatedConcurrently() throws Exception {
    Cache2kCoreProviderImpl provider = (Cache2kCoreProviderImpl) CacheManager.PROVIDER;
    ClassLoader cl = getClass().getClassLoader();
    String name = getClass().getSimpleName() + "-concurrent";
    AtomicReference<CacheManager> result = new AtomicReference<>();
    Thread thread = new Thread(() -> result.set(provider.getManager(cl, name, false)));
    CacheManager created;
    synchronized (provider.getLockObject()) {
      thread.start();
      waitFor("thread blocked on provider lock", () -> {
        assertThat(thread.isAlive()).isTrue();
        return thread.getState() == Thread.State.BLOCKED;
      });
      created = provider.getManager(cl, name, false);
    }
    joinThread(thread);
    try {
      assertThat(result.get()).isSameAs(created);
    } finally {
      created.close();
    }
  }

  @Test
  public void providerNullClassLoader() {
    Cache2kCoreProviderImpl provider = (Cache2kCoreProviderImpl) CacheManager.PROVIDER;
    assertThatThrownBy(() -> provider.getManager(null, "nullClassLoader"))
      .isInstanceOf(NullPointerException.class);
    provider.close(null, "notExistingManager");
    provider.close(new ClassLoader() { }, "notExistingManager");
  }

  /**
   * A closed manager has no active caches.
   */
  @Test
  public void closedManagerHasNoActiveCaches() {
    CacheManager mgr = CacheManager.getInstance(getClass().getSimpleName() + "-closed");
    org.cache2k.api.Cache2kBuilder.forUnknownTypes().manager(mgr).build();
    assertThat(mgr.getActiveCaches()).hasSize(1);
    mgr.close();
    assertThat(mgr.getActiveCaches()).isEmpty();
  }

  /**
   * A cache that fails to close is closed and removed from the manager: the name can be used
   * again and the manager closes.
   */
  @Test
  public void closeFailsRemovedFromManager() {
    CacheManager mgr = CacheManager.getInstance(getClass().getSimpleName() + "-closeFails");
    Cache<Integer, Integer> failing = Cache2kBuilder.of(Integer.class, Integer.class)
      .manager(mgr)
      .name("failing")
      .loader(new CloseFailsLoader())
      .build();
    Cache<Integer, Integer> other = Cache2kBuilder.of(Integer.class, Integer.class)
      .manager(mgr)
      .name("other")
      .build();
    assertThatThrownBy(failing::close)
      .isInstanceOf(CacheException.class)
      .hasRootCauseMessage("close");
    assertThat(failing.isClosed()).isTrue();
    assertThat(mgr.getActiveCaches()).containsExactly(other);
    assertThat(mgr.toString()).contains("activeCaches=[other]");
    Cache<Integer, Integer> again = Cache2kBuilder.of(Integer.class, Integer.class)
      .manager(mgr)
      .name("failing")
      .build();
    assertThat(mgr.getActiveCaches()).containsExactlyInAnyOrder(other, again);
    mgr.close();
    assertThat(again.isClosed()).isTrue();
    assertThat(mgr.toString()).contains("closed=true");
  }

  static class CloseFailsLoader implements CacheLoader<Integer, Integer>, AutoCloseable {
    @Override
    public Integer load(Integer key) { return key; }

    @Override
    public void close() {
      throw new IllegalStateException("close");
    }
  }

}
