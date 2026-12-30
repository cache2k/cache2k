// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.spi;

import org.cache2k.api.Cache;
import org.cache2k.core.internal.InternalCacheCloseContext;
import org.cache2k.core.internal.InternalCacheBuildContext;

/**
 * Interface to implement additional service providers that get notified
 * on a lifecycle change of the cache. Used for JMX support.
 *
 * @author Jens Wilke
 */
public interface CacheLifeCycleListener {

  <K, V> void cacheCreated(Cache<K, V> cache, InternalCacheBuildContext<K, V> ctx);

 <K, V> void cacheClosed(Cache<K, V> cache, InternalCacheCloseContext ctx);

}
