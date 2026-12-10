// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.api.InternalCacheBuildContext;

/**
 * Overwrite methods so the integer value gets stored directly in the
 * {@code Entry.hashCode} field and {@code Entry.value} is set to null.
 *
 * @author Jens Wilke
 */
public class IntHeapCache<V> extends HeapCache<Integer, V> {

  public IntHeapCache(InternalCacheBuildContext<Integer, V> ctx) {
    super(ctx);
  }

  @Override
  public Integer toEntryKey(Integer key) {
    return null;
  }

  @Override
  public int toStoredHashCodeOrKey(Integer key, int hc) {
    return key;
  }

  @Override
  public int spreadHashFromEntry(Entry e) {
    return spreadHash(e.hashCode);
  }

  @Override
  public Integer keyObjFromEntry(Entry<Integer, V> e) {
    return e.hashCode;
  }

  /**
   * Modified hash table implementation. Rehash needs to calculate the correct hash code again.
   */
  @Override
  public StampedHash<Integer, V> createHashTable() {
    return new StampedHash<Integer, V>(this) {
      @Override
      protected int spreadHashFromEntry(int hc) {
        return spreadHash(hc);
      }

      @Override
      protected boolean keyObjIsEqual(Integer key, Entry e) {
        return true;
      }
    };
  }

}
