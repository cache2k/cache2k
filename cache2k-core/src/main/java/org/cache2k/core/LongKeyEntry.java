// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

/**
 * Entry of the {@link LongHeapCache}: the key is stored in {@link #hashCode}, there is
 * no key object. The class only marks the key type, so {@link Entry#getKey()} returns
 * a {@code Long}. It has no fields and must not override methods, so calls on entries
 * stay monomorphic when caches with different key types are used.
 */
final class LongKeyEntry<V> extends Entry<Long, V> {

  LongKeyEntry(long key) {
    super(null, key);
  }

}
