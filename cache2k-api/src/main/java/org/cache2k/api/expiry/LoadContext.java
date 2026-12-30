// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.expiry;

import org.cache2k.api.CacheEntry;
import org.cache2k.api.DataAware;
import org.jspecify.annotations.Nullable;

/**
 * Information about a completed load, passed to a policy that runs after the load.
 * Like the {@link ExpiryPolicy}, the policy sees the key and the entry before the load.
 * In addition, it sees whether the load was a refresh and the timing of the load.
 * The loaded value or the load exception is passed on separately, depending on the
 * outcome of the load, see {@link RefreshAheadPolicy.RefreshContext#getValue()} and
 * {@link RefreshAheadPolicy#refreshAheadTimeAfterException}.
 *
 * <p>The context is only valid during the call to the policy.
 *
 * @param <K> type of the cache key
 * @param <V> type of the cache value
 * @param <T> type of the data a policy stores in the entry, see {@link #setUserData(Object)}
 * @see RefreshAheadPolicy.RefreshContext
 * @since 3.0
 * @author Jens Wilke
 */
public interface LoadContext<K, V, T> extends DataAware<K, V> {

  /**
   * The key of the loaded entry.
   */
  K getKey();

  /**
   * The entry before the load, the same as {@code currentEntry} in
   * {@link ExpiryPolicy#calculateExpiryTime(Object, Object, long, CacheEntry)}.
   * {@code null} if there was no entry or the entry held an exception.
   * Reading the value of the entry does not count as an access.
   */
  @Nullable CacheEntry<K, V> getCurrentEntry();

  /**
   * {@code True}, if the load had an exception that was suppressed and the existing value
   * is kept. Only true after a load exception.
   */
  boolean isExceptionSuppressed();

  /**
   * {@code True}, if the load was not triggered by a user request, but was a refresh
   */
  boolean isRefreshAhead();

  /**
   * {@code True}, if the value was accessed since the last refresh or initial load.
   * The operation that triggered the initial load does not count as access.
   */
  boolean wasAccessed();

  /**
   * Time when the load started. This is the same time as {@code startTime} in
   * {@link ExpiryPolicy#calculateExpiryTime(Object, Object, long, CacheEntry)}.
   */
  long getStartTime();

  /**
   * Time when the load completed.
   */
  long getCompletedTime();

  /**
   * The current time of the cache clock, identical to {@link #getCompletedTime()}, since
   * the policy is called directly after the load. Use this instead of reading a clock in the
   * policy: the time comes from the clock configured via
   * {@link org.cache2k.api.Cache2kBuilder#timeReference} and no additional clock read is needed.
   */
  long getCurrentTime();

  /**
   * Returns data set by {@link #setUserData(Object)} after an earlier load of this entry,
   * or {@code null} if nothing was set.
   */
  @Nullable T getUserData();

  /**
   * Sets arbitrary data for the entry, available via {@link #getUserData()} after the next
   * load. The data is stored per entry and kept as long as the entry is in the cache.
   * If one class implements several policies, they share the data.
   */
  void setUserData(@Nullable T data);

}
