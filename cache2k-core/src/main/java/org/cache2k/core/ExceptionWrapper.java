// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

 import org.cache2k.api.CacheEntry;
 import org.cache2k.api.io.LoadExceptionInfo;
 import org.cache2k.api.io.ExceptionPropagator;

/**
 * The exception wrapper is used in the value field of the entry, in case of an exception.
 * This way we can store exceptions without needing additional memory, if no exceptions
 * happen.
 *
 * <p>The wrapper is immutable and implements cache entry, this way it can be used
 * returned cache entry directly.
 *
 * @author Jens Wilke
 */
@SuppressWarnings("rawtypes")
public class ExceptionWrapper<K, V> extends ValueWrapper<V> implements LoadExceptionInfo<K, V> {

  private final Throwable exception;
  private final long loadTime;
  private final int count;
  private final long since;
  private final K key;
  private final ExceptionPropagator<K, V> propagator;
  private final long until;

  /**
   * Copy constructor to set until.
   */
  public ExceptionWrapper(ExceptionWrapper<K, V> w, long until) {
    this.exception = w.exception;
    this.loadTime = w.loadTime;
    this.count = w.count;
    this.since = w.since;
    this.key = w.key;
    this.propagator = w.propagator;
    this.until = until;
  }

  public ExceptionWrapper(K key, long now, Throwable ex, ExceptionPropagator<K, V> p) {
    this.key = key;
    loadTime = since = now;
    exception = ex;
    propagator = p;
    until = 0;
    count = 0;
  }

  /**
   * Take over exception information from the entry, which either has
   * no exception, an existing cached exception or a suppressed exception.
   */
  public ExceptionWrapper(K key, Throwable exception,
                          long loadTime, Entry e,
                          ExceptionPropagator<K, V> p) {
    this(key, exception, loadTime, previousExceptionInfo(e), p);
  }

  /**
   * Read with the entry lock: a put or remove may change the entry while the loader runs,
   * see {@link Entry#waitForProcessingOrNeutralizeLoad()}.
   */
  @SuppressWarnings("SynchronizationOnLocalVariableOrMethodParameter")
  private static LoadExceptionInfo previousExceptionInfo(Entry e) {
    synchronized (e) {
      Object v = e.getValueOrException();
      return v instanceof ExceptionWrapper ?
        (LoadExceptionInfo) v : e.getSuppressedLoadExceptionInformation();
    }
  }

  public ExceptionWrapper(K key, Throwable exception,
                          long loadTime, LoadExceptionInfo w,
                          ExceptionPropagator<K, V> p) {
    propagator = p;
    this.exception = exception;
    this.key = key;
    this.loadTime = loadTime;
    if (w != null) {
      since = w.getSinceTime();
      count = w.getRetryCount() + 1;
    } else {
      since = this.loadTime;
      count = 0;
    }
    until = 0;
  }

  public K getKey() {
    return key;
  }

  @Override
  public V getValue() {
    throw generateExceptionToPropagate();
  }

  @Override
  public ExceptionPropagator<K, V> getExceptionPropagator() { return propagator; }

  @Override
  public Throwable getException() {
    return exception;
  }

  @Override
  public long getUntil() {
    return until;
  }

  @Override
  public long getLoadTime() {
    return loadTime;
  }

  @Override
  public int getRetryCount() {
    return count;
  }

  @Override
  public long getSinceTime() {
    return since;
  }

  /**
   * The exception wrapper instance is also used as {@link CacheEntry} directly and
   * returned by {@link org.cache2k.api.Cache#getEntry(Object)}
   */
  public String toString() {
    return "ExceptionWrapper{key=" + getKey() + ", exception=" + exception + "}";
  }

}
