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
 * @author Jens Wilke
 */
public interface RefreshAheadPolicy<K, V, T> extends DataAware<K, V> {

  @SuppressWarnings("Convert2Diamond")
  RefreshAheadPolicy<?, ?, ?> LEGACY_DEFAULT = new RefreshAheadPolicy<Object, Object, Object>() {
    @Override
    public long refreshAheadTime(LoadContext<Object> ctx) {
      return ctx.getExpiryTime();
    }

    @Override
    public int accessCount(LoadContext<Object> ctx) {
      return ctx.isRefreshAhead() ? 1 : 0;
    }

  };

  @SuppressWarnings("Convert2Diamond")
  RefreshAheadPolicy<?, ?, ?> DEFAULT = new RefreshAheadPolicy<Object, Object, Object>() {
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
   * happen for zero or negative values or values greater or equal to the expiry time.
c   */
  long refreshAheadTime(LoadContext<T> ctx);

  /**
   * Access count required from now until the refresh ahead time is reached.
   * If the count is met or exceeded, the refresh ahead is triggered.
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
     *
     */
    boolean wasAccessed();

    /**
     * {@code true}, if load request, includes refresh
     */
    boolean isLoad();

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
