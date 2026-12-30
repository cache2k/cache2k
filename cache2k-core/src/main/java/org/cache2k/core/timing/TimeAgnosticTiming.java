// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.core.Entry;
import org.cache2k.api.expiry.ExpiryPolicy;
import org.cache2k.api.io.LoadExceptionInfo;

/**
 * Base class for all timing handlers that actually need not to know the current time.
 */
public abstract class TimeAgnosticTiming<K, V> extends Timing<K, V> {

  /** Used as default */
  public static final Timing ETERNAL = new EternalTiming();
  public static final Timing ETERNAL_IMMEDIATE = new EternalImmediate();
  public static final Timing IMMEDIATE = new Immediate();

  static class EternalImmediate<K, V> extends TimeAgnosticTiming<K, V> {

    @Override
    public long calculateExpiry(Entry<K, V> e, V value, long loadTime) {
      return ExpiryPolicy.ETERNAL;
    }

    @Override
    public long cacheExceptionUntil(Entry<K, V> e, LoadExceptionInfo inf) {
      return 0;
    }

    @Override
    public long suppressExceptionUntil(Entry<K, V> e, LoadExceptionInfo inf) {
      return 0;
    }

  }

  static class Immediate<K, V> extends TimeAgnosticTiming<K, V> {

    @Override
    public long calculateExpiry(Entry<K, V> e, V value, long loadTime) {
      return 0;
    }

    @Override
    public long cacheExceptionUntil(Entry<K, V> e, LoadExceptionInfo inf) {
      return 0;
    }

    @Override
    public long suppressExceptionUntil(Entry<K, V> e, LoadExceptionInfo inf) {
      return 0;
    }

    @Override
    public long getExpiryAfterWriteTicks() {
      return 0;
    }

  }

  static class EternalTiming<K, V> extends TimeAgnosticTiming<K, V> {

    @Override
    public long calculateExpiry(Entry<K, V> e, V value, long loadTime) {
      return ExpiryPolicy.ETERNAL;
    }

    @Override
    public long cacheExceptionUntil(Entry<K, V> e, LoadExceptionInfo inf) {
      return ExpiryPolicy.ETERNAL;
    }

    @Override
    public long suppressExceptionUntil(Entry<K, V> e, LoadExceptionInfo inf) {
      return ExpiryPolicy.ETERNAL;
    }

  }
}
