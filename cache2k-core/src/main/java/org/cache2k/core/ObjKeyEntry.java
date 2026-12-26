// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

/**
 * Entry with a key object, the entry of the {@link HeapCache} for keys other than
 * {@code Integer} and {@code Long}. Final, like {@link IntKeyEntry} and {@link LongKeyEntry},
 * so the JIT sees the entry classes of one family only and a call on an entry stays
 * monomorphic or bimorphic.
 */
public final class ObjKeyEntry<K, V> extends Entry<K, V> {

  private final K key;

  /**
   * @param key the key object
   * @param hashCode the spread hash code, see {@link Entry#hashCode}
   */
  public ObjKeyEntry(K key, long hashCode) {
    super(hashCode);
    this.key = key;
  }

  /** Entry without key, for dummies, never asked for its key */
  public ObjKeyEntry() {
    this(null, 0);
  }

  @Override
  public K getKey() {
    return key;
  }

  @Override
  public K getKeyObj() {
    return key;
  }

}
