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
import org.cache2k.io.LoadExceptionInfo;

/**
 * Controls whether and when a loaded value is refreshed in the background, before or when
 * it expires. A refresh calls the {@link org.cache2k.io.CacheLoader} without blocking
 * readers. Requests continue to get the current value until the refresh has completed and
 * the new value is stored.
 *
 * <p>The policy is called after each load, either a load triggered by a request or a
 * refresh, after the {@link ExpiryPolicy} or the
 * {@link org.cache2k.io.ResiliencePolicy} has determined the expiry time. Like the
 * {@link ExpiryPolicy}, it sees the key, the loaded value and the entry before the load,
 * see {@link RefreshContext}. It decides two things:
 *
 * <ul>
 *   <li>{@link #refreshAheadTime(RefreshContext)}: the point in time for the refresh, at the
 *   latest the expiry time</li>
 *   <li>{@link #minimumAccessCount(RefreshContext, long)}: how often the entry needs to be
 *   accessed until the refresh time, to actually do the refresh. Entries not accessed often
 *   enough are not refreshed and expire at their expiry time. Called after
 *   {@code refreshAheadTime} and only if a refresh is requested.</li>
 * </ul>
 *
 * <p>Load exceptions are kept apart from the regular path, the same way as the
 * {@link org.cache2k.io.ResiliencePolicy} is apart from the {@link ExpiryPolicy}:
 * {@link #refreshAheadTime(RefreshContext)} and
 * {@link #minimumAccessCount(RefreshContext, long)} are only called after a successful
 * load and always see a value. After a load exception that is cached or suppressed,
 * {@link #refreshAheadTimeAfterException(LoadContext, LoadExceptionInfo)} is called instead.
 * By default, no refresh is done after an exception.
 *
 * <p>The access count avoids refreshing entries nobody asks for. Each refresh needs a
 * loader call, so refreshing every entry would keep the whole cache content loaded
 * forever.
 *
 * <p>The policy is set via
 * {@link org.cache2k.Cache2kBuilder#refreshAheadPolicy(RefreshAheadPolicy)}. The
 * builder flag {@link org.cache2k.Cache2kBuilder#refreshAhead(boolean)} uses
 * {@link #DEFAULT}. A refresh ahead policy only has an effect with a loader and an
 * expiry time, either a fixed one via {@link org.cache2k.Cache2kBuilder#expireAfterWrite} or via an
 * {@link ExpiryPolicy}. One class may implement both the {@link ExpiryPolicy} and the
 * refresh ahead policy, to calculate the expiry and refresh time with the same logic.
 *
 * <p>An entry that is refreshed but not accessed afterwards is not refreshed again with the
 * default policies. With a fixed expiry duration this means an entry not accessed stays at
 * most two times the duration in the cache, after the last access.
 *
 * <p>Design decision: The policy has no method to decide whether to refresh
 * when the refresh time is reached, or to react to a rejected refresh.
 * If a refresh is rejected because no loader thread is available, the entry is kept until
 * its expiry time. A decision method can be added later as default method without
 * breaking existing implementations.
 *
 * @author Jens Wilke
 */
public interface RefreshAheadPolicy<K, V, T> extends DataAware<K, V> {

  /**
   * Refresh behavior of cache2k version 2, when refresh ahead was enabled via
   * {@link org.cache2k.Cache2kBuilder#refreshAhead(boolean)}. Since version 3, the flag uses
   * {@link #DEFAULT}, set this policy via
   * {@link org.cache2k.Cache2kBuilder#refreshAheadPolicy(RefreshAheadPolicy)} to keep the
   * previous behavior. After a load triggered by a request the entry is always refreshed when it expires, regardless of whether it was
   * accessed. After a refresh, the entry is only refreshed again if it was accessed at
   * least once since the refresh, otherwise it expires.
   *
   * <p>As a consequence, an entry stays in the cache for two times the expiry duration
   * after it was loaded, also when it is never accessed. Use {@link #DEFAULT} to
   * avoid refreshing entries that are not accessed after the initial load.
   *
   * <p>Like in version 2, a cached load exception after a load triggered by a request is
   * refreshed when the exception expires, which means one retry in the background.
   * After a refresh with an exception, there is no further refresh.
   */
  @SuppressWarnings("Convert2Diamond")
  RefreshAheadPolicy<Object, Object, Object> LEGACY_DEFAULT = new RefreshAheadPolicy<Object, Object, Object>() {
    @Override
    public long refreshAheadTime(RefreshContext<Object, Object, Object> ctx) {
      return ctx.getExpiryTime();
    }

    @Override
    public int minimumAccessCount(RefreshContext<Object, Object, Object> ctx, long refreshTime) {
      return ctx.isRefreshAhead() ? 1 : 0;
    }

    @Override
    public long refreshAheadTimeAfterException(LoadContext<Object, Object, Object> ctx,
                                               LoadExceptionInfo<Object, Object> info) {
      return ctx.isRefreshAhead() ? ExpiryTimeValues.ETERNAL : info.getUntil();
    }

  };

  /**
   * Used by {@link org.cache2k.Cache2kBuilder#refreshAhead(boolean)}.
   * Refresh at the expiry time if the entry was accessed at least once since it was
   * loaded or refreshed. The request that triggered the load does not count as access.
   * An entry that is not accessed expires and is removed at its expiry time. The next
   * request loads it again.
   *
   * <p>Compared to {@link #LEGACY_DEFAULT}, entries loaded once and never accessed again
   * are not refreshed, which saves loader calls and keeps fewer unused entries in the
   * cache. There is no refresh after a load exception.
   *
   * <p>Since the refresh happens at the expiry time, the value may be outdated during the
   * refresh, while the loader is running. With {@link org.cache2k.Cache2kBuilder#sharpExpiry}
   * the outdated value is not visible after the expiry time and a request loads the value. To refresh before
   * the value expires, implement a policy that returns an earlier time in
   * {@link #refreshAheadTime(RefreshContext)}.
   */
  @SuppressWarnings("Convert2Diamond")
  RefreshAheadPolicy<Object, Object, Object> DEFAULT = new RefreshAheadPolicy<Object, Object, Object>() {
    @Override
    public long refreshAheadTime(RefreshContext<Object, Object, Object> ctx) {
      return ctx.getExpiryTime();
    }

    @Override
    public int minimumAccessCount(RefreshContext<Object, Object, Object> ctx, long refreshTime) {
      return 1;
    }

  };

  /**
   * Calculate the refresh ahead time, called after a successful load or refresh and after
   * the expiry policy was run to determine the expiry time. Never called after a load
   * exception, see {@link #refreshAheadTimeAfterException(LoadContext, LoadExceptionInfo)}.
   *
   * <p>The returned value is a point in time, the same as in the {@link ExpiryPolicy}:
   * <ul>
   *   <li>A time up to now, including {@code 0} or negative values, means an immediate
   *   refresh.</li>
   *   <li>A time up to the expiry time means a refresh at that time. A value equal to the
   *   expiry time does a refresh when the entry expires, which is the behavior of the
   *   {@link #DEFAULT} policy.</li>
   *   <li>A time after the expiry time, e.g. {@link ExpiryTimeValues#ETERNAL}, means no
   *   refresh, the entry expires at its expiry time.</li>
   * </ul>
   *
   * <p>The policy is only called after a load. An update by {@code put} cancels a pending
   * refresh and the entry expires normally. The next load applies the policy again.
   * {@code expireAt} with a time in the future means the value is outdated at that time;
   * the entry is refreshed at the new time, without calling the policy.
   *
   * <p>If the refresh time is before the expiry time and no refresh is done, because the
   * access count is not reached, the entry stays in the cache until its expiry time.
   * If a refresh is still ongoing when the expiry time is reached, the previous value stays
   * visible until the refresh is completed, unless sharp expiry is requested.
   */
  long refreshAheadTime(RefreshContext<K, V, T> ctx);

  /**
   * Minimum number of accesses from now until the refresh time, required to do the refresh.
   * If the count is met or exceeded, the refresh is done at the refresh time, otherwise
   * there is no refresh and the entry expires at its expiry time. {@code 0} means the refresh
   * is done regardless of accesses. The request that triggered the load does not count as
   * access.
   *
   * <p>Called directly after {@link #refreshAheadTime(RefreshContext)} and only if
   * a refresh is requested.
   *
   * @param refreshTime the point in time of the refresh, as returned by
   *                    {@link #refreshAheadTime(RefreshContext)}, but not earlier than
   *                    {@link LoadContext#getCurrentTime()}. Can be used to calculate the
   *                    access count from the time span until the refresh.
   */
  int minimumAccessCount(RefreshContext<K, V, T> ctx, long refreshTime);

  /**
   * Calculate the refresh time after a load exception that is cached or suppressed by the
   * {@link org.cache2k.io.ResiliencePolicy}. Not called if the exception is not cached.
   * The {@link LoadExceptionInfo} contains the exception and with
   * {@link LoadExceptionInfo#getUntil()} the time until the exception is cached or the
   * previous value is kept. If the exception is suppressed, the previous value is
   * available via {@link LoadContext#getCurrentEntry()}.
   *
   * <p>The returned value follows the same convention as
   * {@link #refreshAheadTime(RefreshContext)}, a time after {@link LoadExceptionInfo#getUntil()}
   * means no refresh. A refresh after an exception happens regardless of accesses.
   *
   * <p>By default, no refresh is done after an exception, retries are controlled by the
   * resilience policy and the next request loads again. To retry the load in the
   * background when the exception expires, return {@code info.getUntil()}.
   *
   * @return {@link ExpiryTimeValues#ETERNAL} by default, which means no refresh
   */
  default long refreshAheadTimeAfterException(LoadContext<K, V, T> ctx,
                                              LoadExceptionInfo<K, V> info) {
    return ExpiryTimeValues.ETERNAL;
  }

  /**
   * Context for the refresh ahead policy after a successful load. In addition to the
   * information about the load, it contains the loaded value and the expiry time calculated
   * by the expiry policy.
   *
   * @since 3.0
   */
  interface RefreshContext<K, V, T> extends LoadContext<K, V, T> {

    /**
     * The loaded value.
     */
    V getValue();

    /**
     * The expiry time as calculated by the expiry policy or resilience policy.
     * Always a positive value. If the expiry or resilience policy decides
     * for immediate expiry, the refresh ahead policy is not utilized.
     */
    long getExpiryTime();

  }

}
