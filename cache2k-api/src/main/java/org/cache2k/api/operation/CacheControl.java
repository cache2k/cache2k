// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.operation;

import org.cache2k.api.Cache;

/**
 * Combined interface for introspection and control functions of a cache relevant
 * for management and monitoring.
 *
 * @author Jens Wilke
 */
public interface CacheControl extends CacheOperation, CacheInfo {

  /**
   * Request the management interface of the given cache.
   */
  static CacheControl of(Cache<?, ?> cache) {
    return cache.requestInterface(CacheControl.class);
  }

  /**
   * Returns a snapshot of cache statistics if this cache supports statistics
   * or {@code null} otherwise.
   */
  CacheStatistics sampleStatistics();

}
