// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.util.Util;
import org.cache2k.expiry.ExpiryTimeValues;
import org.cache2k.io.CacheLoaderException;
import org.cache2k.io.LoadExceptionInfo;
import org.cache2k.io.ExceptionPropagator;

import java.time.Instant;

/**
 * Standard behavior of the exception propagator.
 *
 * @author Jens Wilke
 */
public final class DefaultExceptionPropagator<K, V> implements ExceptionPropagator<K, V> {

  public static final DefaultExceptionPropagator<Object, Object> SINGLETON =
    new DefaultExceptionPropagator<>();

  private DefaultExceptionPropagator() { }

  @Override
  public RuntimeException propagateException(LoadExceptionInfo<K, V> loadExceptionInfo) {
    long expiry = loadExceptionInfo.getUntil();
    String txt = "";
    if (expiry > 0) {
      if (expiry == ExpiryTimeValues.ETERNAL) {
        txt = "expiry=ETERNAL, cause: ";
      } else {
        Instant t = Instant.ofEpochMilli(expiry);
        txt = "expiry=" + Util.formatTime(t) + ", cause: ";
      }
    }
    return new CacheLoaderException(txt + loadExceptionInfo.getException(),
      loadExceptionInfo.getException());
  }

}
