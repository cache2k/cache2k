// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

/**
 * Entry of the {@link IntHeapCache}: the key is stored in {@link #hashCode}, there is
 * no key object. Final, see {@link ObjKeyEntry}.
 */
final class IntKeyEntry<V> extends Entry<Integer, V> {

  IntKeyEntry(int key) {
    super(key);
  }

  @Override
  public Integer getKey() {
    return Integer.valueOf((int) hashCode);
  }

  /** No key object, the key is in {@link #hashCode} */
  @Override
  public Integer getKeyObj() {
    return null;
  }

}
