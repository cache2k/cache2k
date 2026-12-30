// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.processor;

import org.cache2k.api.DataAware;

/**
 * Identical to the processor but does not return a result.
 *
 * @author Jens Wilke
 * @see EntryProcessor
 */
public interface EntryMutator<K, V> extends DataAware<K, V> {

  /**
   * @see EntryProcessor#process(MutableCacheEntry)
   */
  void mutate(MutableCacheEntry<K, V> entry) throws Exception;

}
