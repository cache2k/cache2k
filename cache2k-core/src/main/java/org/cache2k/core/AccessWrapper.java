// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;

/**
 * @author Jens Wilke
 */
public class AccessWrapper<V> extends ValueWrapper<V> {

  private static final AtomicIntegerFieldUpdater<AccessWrapper> UPDATER =
    AtomicIntegerFieldUpdater.newUpdater(AccessWrapper.class, "countDown");
  private volatile int countDown;
  private final V value;
  private final int initialCount;
  private final Entry<?, V> entry;

  public static <V> Object of(Entry<?, V> e, V value, int accessCount) {
    int count = accessCount >= Integer.MAX_VALUE ? Integer.MAX_VALUE : accessCount + 1;
    return new AccessWrapper<V>(e, value, count);
  }

  public static boolean shouldRefresh(Object valueOrWrapper) {
    if (valueOrWrapper instanceof AccessWrapper) {
      return ((AccessWrapper<?>) valueOrWrapper).countDown <= 1;
    }
    return true;
  }

  public static boolean wasAccessed(Object valueOrWrapper) {
    if (valueOrWrapper instanceof AccessWrapper) {
      AccessWrapper<?> wrapper = (AccessWrapper<?>) valueOrWrapper;
      return wrapper.countDown != wrapper.initialCount;
    }
    return true;
  }

  private AccessWrapper(Entry<?, V> entry, V value, int accessCount) {
    assert !(value instanceof AccessWrapper);
    this.value = value;
    this.entry = entry;
    this.countDown = accessCount;
    this.initialCount = accessCount;
  }

  @Override
  public V getValue() {
    Object v = getValueOrException();
    if (v instanceof ExceptionWrapper) {
      ((ExceptionWrapper<?, ?>) v).getValue();
    }
    return (V) v;
  }

  /**
   * Count down and reset wrapper when zero is reached.
   */
  public V getValueOrException() {
    int countResult = UPDATER.decrementAndGet(this);
    if (countResult <= 0) {
      synchronized (entry) {
        if (entry.getValueOrWrapper() == this) {
          entry.setValueOrWrapper(value);
        }
      }
    }
    return value;
  }

  public V getValueNoTouch() {
    return value;
  }

}
