// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.event;

import org.cache2k.api.Cache;
import org.cache2k.api.config.CacheBuildContext;

import java.util.concurrent.CompletableFuture;

/**
 * @author Jens Wilke
 */
public interface CacheCreatedListener extends CacheLifecycleListener {

  /**
   * A new cache has been created.
   *
   * @param ctx The build context of the cache. The listener may read
   *            but not modify its configuration parameters.
   * @return {@code null} or a CompletableFuture, if this method uses async
   *         processing
   */
  <K, V> CompletableFuture<Void> onCacheCreated(Cache<K, V> cache,
                                                CacheBuildContext<K, V> ctx);

}
