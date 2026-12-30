// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.event;

import org.cache2k.api.Cache;

import java.util.concurrent.CompletableFuture;

/**
 * Listener called when cache is closed. This is intended for resource cleanup
 * of cache customizations.
 *
 * @author Jens Wilke
 */
public interface CacheClosedListener extends CacheLifecycleListener {

  /**
   * Called when cache is closed.
   *
   * @param cache The cache that is closed. The cache object can be used
   *              to retrieve the name and the associated manager.
   *              No operations are allowed. The instance is always the
   *              originally created cache and not the wrapped cache in
   *              case {@link org.cache2k.api.config.CacheWrapper} is effective.
   * @return {@code null} or a CompletableFuture, if this method uses async
   *         processing
   */
  CompletableFuture<Void> onCacheClosed(Cache<?, ?> cache);

}
