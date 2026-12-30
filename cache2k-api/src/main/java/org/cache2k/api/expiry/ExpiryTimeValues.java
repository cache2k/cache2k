// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.expiry;

import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.io.ResiliencePolicy;
import org.cache2k.api.processor.MutableCacheEntry;

/**
 * Expiry time values that have a special meaning. Used for expressive return values in the
 * customizations {@link ResiliencePolicy} and {@link ExpiryPolicy}
 * as well as {@link org.cache2k.api.Cache#expireAt(Object, long)}.
 *
 * <p>Users may want to use the class {@link Expiry} with additional utility methods as
 * alternative.
 *
 * @author Jens Wilke
 * @see ExpiryPolicy
 * @see ResiliencePolicy
 * @see org.cache2k.api.Cache#expireAt
 * @see org.cache2k.api.processor.MutableCacheEntry#setExpiryTime(long)
 * @see Expiry
 */
public interface ExpiryTimeValues {

  /**
   * Don't change the expiry of the entry. This can be used for an update.
   * This is also used for an undefined / not applicable expiry time value
   * in {@link MutableCacheEntry#getExpiryTime()}. The value is
   * identical to {@link Cache2kConfig#UNSET_LONG}
   */
  long NEUTRAL = Cache2kConfig.UNSET_LONG;

  /**
   * The value expires immediately and will not be cached. No refreshing is started.
   */
  long NOW = 0;

  /**
   * Expires the entry and starts a refresh if {@link org.cache2k.api.Cache2kBuilder#refreshAhead}
   * is enabled. With a positive value the current value is visible until the refresh is complete.
   * With a negative value a {@code get()} requests will block until the refreshed value
   * is available.
   *
   * <p>Rationale: Any value in the past does and between the current time, does
   * the same as if the time is reached just now.
   */
  long REFRESH = 1234;

  /**
   * Return value signalling to keep the value forever in the cache, switching off expiry.
   * If the cache has a static expiry time configured, then this is used instead.
   */
  long ETERNAL = Long.MAX_VALUE;

}
