// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.core.Entry;

/**
 * Internal eviction event from eviction. Gets passed on the the application
 * by the cache implementation.
 *
 * @author Jens Wilke
 */
public interface InternalEvictionListener<K, V> {

  InternalEvictionListener NO_OPERATION = e -> { };

  void onEvictionFromHeap(Entry<K, V> e);

}
