// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.util.Util;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.api.io.CacheLoaderException;
import org.cache2k.api.io.LoadExceptionInfo;
import org.cache2k.api.io.ExceptionPropagator;
import org.cache2k.api.operation.TimeReference;

/**
 * Standard behavior of the exception propagator.
 *
 * @author Jens Wilke
 */
public final class DefaultExceptionPropagator<K, V> implements ExceptionPropagator<K, V> {

  public static final DefaultExceptionPropagator<Object, Object> SINGLETON =
    new DefaultExceptionPropagator<>(TimeReference.DEFAULT);

  /**
   * Propagator that formats the expiry time in the message with the time reference of the
   * cache.
   */
  @SuppressWarnings("unchecked")
  public static <K, V> DefaultExceptionPropagator<K, V> of(TimeReference timeReference) {
    if (timeReference == TimeReference.DEFAULT) {
      return (DefaultExceptionPropagator<K, V>) SINGLETON;
    }
    return new DefaultExceptionPropagator<>(timeReference);
  }

  private final TimeReference timeReference;

  private DefaultExceptionPropagator(TimeReference timeReference) {
    this.timeReference = timeReference;
  }

  @Override
  public RuntimeException propagateException(LoadExceptionInfo<K, V> loadExceptionInfo) {
    long expiry = loadExceptionInfo.getUntil();
    String txt = "";
    if (expiry > 0) {
      if (expiry == ExpiryTimeValues.ETERNAL) {
        txt = "expiry=ETERNAL, cause: ";
      } else {
        txt = "expiry=" + Util.formatTime(timeReference.ticksToInstant(expiry)) + ", cause: ";
      }
    }
    return new CacheLoaderException(txt + loadExceptionInfo.getException(),
      loadExceptionInfo.getException());
  }

}
