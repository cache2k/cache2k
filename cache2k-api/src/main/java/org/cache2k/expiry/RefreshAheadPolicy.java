package org.cache2k.expiry;

/*-
 * #%L
 * cache2k API
 * %%
 * Copyright (C) 2000 - 2022 headissue GmbH, Munich
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import org.cache2k.DataAware;

/**
 * Controls whether and when a loaded value is refreshed in the background, before or when
 * it expires. A refresh calls the {@link org.cache2k.io.CacheLoader} without blocking
 * readers. Requests continue to get the current value until the refresh has completed and
 * the new value is stored.
 *
 * <p>The policy is called after each load, either a load triggered by a request or a
 * refresh, after the {@link ExpiryPolicy} or the
 * {@link org.cache2k.io.ResiliencePolicy} has determined the expiry time. It decides two
 * things:
 *
 * <ul>
 *   <li>{@link #refreshAheadTime(LoadContext)}: the point in time for the refresh, at the
 *   latest the expiry time</li>
 *   <li>{@link #accessCount(LoadContext)}: how often the entry needs to be accessed until
 *   the refresh time, to actually do the refresh. Entries not accessed often enough are
 *   not refreshed and expire at their expiry time.</li>
 * </ul>
 *
 * <p>The access count avoids refreshing entries nobody asks for. Each refresh needs a
 * loader call, so refreshing every entry would keep the whole cache content loaded
 * forever.
 *
 * <p>The policy is set via
 * {@link org.cache2k.Cache2kBuilder#refreshAheadPolicy(RefreshAheadPolicy)}. The
 * builder flag {@link org.cache2k.Cache2kBuilder#refreshAhead(boolean)} uses
 * {@link #LEGACY_DEFAULT}. A refresh ahead policy only has an effect with a loader and an
 * expiry time, either a fixed one via {@link org.cache2k.Cache2kBuilder#expireAfterWrite} or via an
 * {@link ExpiryPolicy}. One class may implement both the {@link ExpiryPolicy} and the
 * refresh ahead policy, to calculate the expiry and refresh time with the same logic.
 *
 * <p>An entry that is refreshed but not accessed afterwards is not refreshed again with the
 * default policies. With a fixed expiry duration this means an entry not accessed stays at
 * most two times the duration in the cache, after the last access.
 *
 * <p>Design decision: The policy has no method to decide whether to refresh
 * when the refresh time is reached, or to react to a failing or rejected refresh.
 * Load exceptions of a refresh are handled by the resilience policy like any other load.
 * If a refresh is rejected because no loader thread is available, the entry is kept until
 * its expiry time. A decision method can be added later as default method without
 * breaking existing implementations.
 *
 * @author Jens Wilke
 */
public interface RefreshAheadPolicy<K, V, T> extends DataAware<K, V> {

  /**
   * Refresh behavior of cache2k version 2, used when refresh ahead is enabled via
   * {@link org.cache2k.Cache2kBuilder#refreshAhead(boolean)}. After a load triggered by a
   * request the entry is always refreshed when it expires, regardless of whether it was
   * accessed. After a refresh, the entry is only refreshed again if it was accessed at
   * least once since the refresh, otherwise it expires.
   *
   * <p>As a consequence, an entry stays in the cache for two times the expiry duration
   * after it was loaded, also when it is never accessed. Use {@link #DEFAULT} to
   * avoid refreshing entries that are not accessed after the initial load.
   */
  @SuppressWarnings("Convert2Diamond")
  RefreshAheadPolicy<Object, Object, Object> LEGACY_DEFAULT = new RefreshAheadPolicy<Object, Object, Object>() {
    @Override
    public long refreshAheadTime(LoadContext<Object> ctx) {
      return ctx.getExpiryTime();
    }

    @Override
    public int accessCount(LoadContext<Object> ctx) {
      return ctx.isRefreshAhead() ? 1 : 0;
    }

  };

  /**
   * Refresh at the expiry time if the entry was accessed at least once since it was
   * loaded or refreshed. The request that triggered the load does not count as access.
   * An entry that is not accessed expires and is removed at its expiry time. The next
   * request loads it again.
   *
   * <p>Compared to {@link #LEGACY_DEFAULT}, entries loaded once and never accessed again
   * are not refreshed, which saves loader calls and keeps fewer unused entries in the
   * cache.
   *
   * <p>Since the refresh happens at the expiry time, the value may be outdated during the
   * refresh, while the loader is running. With {@link org.cache2k.Cache2kBuilder#sharpExpiry}
   * the outdated value is not visible after the expiry time and a request loads the value. To refresh before
   * the value expires, implement a policy that returns an earlier time in
   * {@link #refreshAheadTime(LoadContext)}.
   */
  @SuppressWarnings("Convert2Diamond")
  RefreshAheadPolicy<Object, Object, Object> DEFAULT = new RefreshAheadPolicy<Object, Object, Object>() {
    @Override
    public long refreshAheadTime(LoadContext<Object> ctx) {
      return ctx.getExpiryTime();
    }

    @Override
    public int accessCount(LoadContext<Object> ctx) {
      return 1;
    }

  };

  /**
   * Calculate refresh ahead time, called after a load or refresh and after the expiry or
   * resilience policy was run to determine the refresh ahead time. No refresh ahead will
   * happen for zero or negative values or values greater than the expiry time.
   * A value equal to the expiry time does a refresh when the entry expires, which is
   * the behavior of the {@link #DEFAULT} policy.
   *
   * <p>The policy is only called after a load. An update by {@code put} or
   * {@code expireAt} cancels a pending refresh and the entry expires normally. The next
   * load applies the policy again.
   *
   * <p>If the refresh time is before the expiry time and no refresh is done, because the
   * access count is not reached, the entry stays in the cache until its expiry time.
   * If a refresh is still ongoing when the expiry time is reached, the previous value stays
   * visible until the refresh is completed, unless sharp expiry is requested.
   */
  long refreshAheadTime(LoadContext<T> ctx);

  /**
   * Access count required from now until the refresh ahead time is reached.
   * If the count is met or exceeded, the refresh ahead is triggered. Only called if
   * a refresh ahead time is requested via {@link #refreshAheadTime(LoadContext)}.
   */
  int accessCount(LoadContext<T> ctx);

  interface LoadContext<T> {

    /**
     * An exception happened during loading. The refresh ahead policy is not called when the
     * exception is not cached.
     */
    boolean isLoadException();

    /**
     *{@code True}, if exception was suppressed and existing value is returned
     */
    boolean isExceptionSuppressed();

    /**
     * {@code True}, if the load was not triggered by a user request
     */
    boolean isRefreshAhead();

    /**
     * Start time of operation.
     */
    long getStartTime();

    /**
     * Stop time of operation.
     */
    long getStopTime();

    /**
     * The current time, identical to {@link #getStopTime()}
     */
    long getCurrentTime();

    /**
     * The expiry time as calculated by the expiry policy or resilience policy.
     * Always a positive value. If the expiry or resilience policy decides
     * for immediate expiry, the refresh ahead policy is not utilized.
     */
    long getExpiryTime();

    /**
     * {@code True}, if the value was accessed since the last refresh or initial load.
     * The operation that triggered the initial load does not count as access.
     */
    boolean wasAccessed();

    /**
     * Returns data set by {@link #setUserData(Object)} in an earlier call to the policy
     */
    T getUserData();

    /**
     * Sets arbitrary data used by the policy.
     */
    void setUserData(T data);

  }

}
