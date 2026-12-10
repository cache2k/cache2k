// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.io.CacheLoaderException;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Collects result values of a bulk operation.
 *
 * @author Jens Wilke
 */
public class BulkResultCollector<K, V> {

  private int exceptionCount;
  private Throwable anyException;
  private final Map<K, Object> map = new HashMap<>();

  public void put(K key, Object value) {
    map.put(key, value);
    if (value instanceof ExceptionWrapper) {
      anyException = ((ExceptionWrapper<?, ?>) value).getException();
      exceptionCount++;
    }
  }

  /**
   * Return result map or throw exception if every map entry has an exception.
   */
  public Map<K, V> mapOrThrowIfAllFaulty() {
    if (exceptionCount > 0 && exceptionCount == map.size()) {
      throw getAnyLoaderException();
    }
    return new MapValueConverterProxy<K, V, Object>(map) {
      @Override
      protected V convert(Object v) {
        return HeapCache.returnValue(v);
      }
    };
  }

  /**
   * Gets a loader exception if any value represents an exception
   *
   * @return CacheLoaderException or null if no exception is present
   */
  public CacheLoaderException getAnyLoaderException() {
    if (exceptionCount == 0) {
      return null;
    }
    return createBulkLoaderException(exceptionCount, map.size(), anyException);
  }

  public void throwOnAnyLoaderException() {
    if (exceptionCount > 0) {
      throw getAnyLoaderException();
    }
  }

  public static CacheLoaderException createBulkLoaderException(
    int exceptionCount, int operationCount, Throwable example) {
    if (exceptionCount > 1) {
      String txt =
        exceptionCount + " out of " + operationCount + " requests" +
        ", one as cause";
      return new CacheLoaderException(txt, example);
    }
    return new CacheLoaderException(example);
  }

  public void putAll(Collection<EntryAction<K, V, V>> actions) {
    for (EntryAction<K, V, V> action : actions) {
      if (action.isResultAvailable()) {
        put(action.getKey(), action.getResult());
      }
    }
  }

}
