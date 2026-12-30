// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.support;

import org.cache2k.api.io.CacheLoader;
import org.jspecify.annotations.NonNull;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * @author Jens Wilke
 */
public class Loaders {

  public static class IdentLoader<@NonNull T> implements CacheLoader<T, T> {

    @Override
    public T load(T o) {
      return o;
    }

  }

  static final CacheLoader IDENT_LOADER = new IdentLoader();

  public static <K, V> CacheLoader<K, V> identLoader() { return IDENT_LOADER; }

  public static class IdentCountingLoader<T> implements CacheLoader<T, T> {
    AtomicInteger counter = new AtomicInteger();

    public long getCallCount() {
      return counter.get();
    }

    @Override
    public T load(T key) throws Exception {
      counter.getAndIncrement();
      return key;
    }
  }

  public static class CountingLoader implements CacheLoader<Integer, Integer> {
    AtomicInteger counter = new AtomicInteger();

    public long getCallCount() {
      return counter.get();
    }

    @Override
    public Integer load(Integer key) throws Exception {
      return counter.getAndIncrement();
    }
  }

  public static class PatternLoader implements CacheLoader<Integer, Integer> {
    AtomicInteger counter = new AtomicInteger();
    int[] ints;

    public PatternLoader(int... values) {
      ints = values;
    }

    @Override
    public Integer load(Integer key) throws Exception {
      return ints[counter.getAndIncrement() % ints.length];
    }
  }

}
