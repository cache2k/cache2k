// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.CacheException;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

import static org.assertj.core.api.Assertions.fail;
import static org.cache2k.core.CacheManagerImpl.eventuallyThrowException;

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

  @Test(expected = CacheInternalError.class)
  public void eventuallyThrowException_ExceptionAndError() {
    List<Throwable> li = new ArrayList<>();
    li.add(new IllegalArgumentException());
    li.add(new LinkageError());
    eventuallyThrowException(li);
    fail("exception expected");
  }

}
