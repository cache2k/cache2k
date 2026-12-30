// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.api;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheEntry;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import static org.junit.jupiter.api.Assertions.*;

import org.cache2k.api.processor.MutableCacheEntry;
import org.junit.jupiter.api.Test;

import static java.util.Arrays.asList;

/**
 * @author Jens Wilke
 */
@SuppressWarnings("StringConcatenationInLoop")
public class NullnessTest {

  @Test
  public void nonNullTypeAnnotation() {
    Cache<Integer, @NonNull String> cache =
      new Cache2kBuilder<Integer, @NonNull String>() { }
        .build();
    cache.put(125, "abc");
  }

  @SuppressWarnings("nullness")
  @Test
  public void invoke_get() {
    Cache<Integer, String> cache =
      new Cache2kBuilder<Integer, String>() { }
        .build();
    cache.invoke(345, MutableCacheEntry::getValue);
  }

  <T> @NonNull T nonNull(@Nullable T obj) {
    if (obj == null) {
      throw new NullPointerException();
    }
    return obj;
  }

  @Test
  public void increment() {
    Cache<Integer, Integer> cache =
      new Cache2kBuilder<Integer, Integer>() { }
      .build();
    cache.put(123, 1);
    cache.mutate(123, entry -> entry.setValue(nonNull(entry.getValue()) + 1));
  }

}
