// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.api.DataAware;
import org.jspecify.annotations.Nullable;

/**
 * The content of an entry as a {@link ColdStorage} sees it, so the storage does not get the
 * whole entry object. {@code Entry} implements it, the slots of a storage may as well, see
 * {@link ColdStorage.Restore#restore(EntryData, EntryData)}.
 *
 * @author Jens Wilke
 */
public interface EntryData<K, V> extends DataAware<K, V> {

  /** The key object, {@code null} for int and long keys, see {@link #getStoredHashCode()} */
  @Nullable K getKeyObj();

  /**
   * The spread hash code, or the key itself for int and long keys, as stored in the entry, see
   * {@code Entry.hashCode}.
   */
  long getStoredHashCode();

  /** The value as stored, the wrapper of a sharp expiry included, see {@code Entry} */
  Object getRawValueOrWrapper();

  /** The expiry state, see {@code Entry.getRawExpiry()} */
  long getRawExpiry();

  /** Hot flag, idle stamp and compressed weight of the entry, see {@code Entry} */
  int getHotAndWeight();

}
