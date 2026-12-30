// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.operation;

import org.cache2k.core.AccessWrapper;
import org.cache2k.api.processor.MutableCacheEntry;

/**
 * A entry on the heap cache, used for reading.
 * Only the relevant properties are defined to implement the cache
 * semantics on it.
 *
 * <p>This interface is used to make sure the operation semantics
 * pass on the valueOrException property as result, which is needed
 * to propagate the exception correctly.
 *
 * @author Jens Wilke
 */
public interface ExaminationEntry<K, V> {

  /** Associated key */
  K getKey();

  /** Associated value or the {@link org.cache2k.core.ExceptionWrapper} */
  Object getValueOrException();

  /** Get raw stored value in the entry */
  Object getValueOrWrapper();

  default Object getValueOrExceptionNoAccess() {
    Object v = getValueOrWrapper();
    if (v instanceof AccessWrapper) {
      return ((AccessWrapper<?>) v).getValueNoTouch();
    }
    return v;
  }

  long getModificationTime();

  /**
   * @see MutableCacheEntry#getExpiryTime()
   */
  long getExpiryTime();
}
