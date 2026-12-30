// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.api.CacheEntry;
import org.jspecify.annotations.Nullable;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.core.internal.InternalCacheBuildContext;
import org.cache2k.core.internal.InternalCacheCloseContext;
import org.cache2k.core.Entry;
import org.cache2k.core.ExceptionWrapper;
import org.cache2k.api.expiry.LoadContext;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.api.expiry.Expiry;
import org.cache2k.api.expiry.ExpiryPolicy;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.api.io.LoadExceptionInfo;
import org.cache2k.api.io.ResiliencePolicy;

/**
 * Expiry time is constant
 *
 * @author Jens Wilke
 */
public class StaticTiming<K, V> extends Timing<K, V> {

  protected final ResiliencePolicy<K, V> resiliencePolicy;
  protected final TimeReference clock;
  protected final boolean sharpExpiry;
  @Nullable protected final RefreshAheadPolicy<K, V, Object> refreshAheadPolicy;
  protected final long expiryTicks;
  private final Timer timer;
  private TimerEventListener<K, V> target;

  StaticTiming(InternalCacheBuildContext<K, V> buildContext,
               ResiliencePolicy<K, V> resiliencePolicy) {
    clock = buildContext.getTimeReference();
    Cache2kConfig<K, V> cfg = buildContext.getConfig();
    if (cfg.getExpireAfterWrite() == null
      || cfg.getExpireAfterWrite() == Cache2kConfig.EXPIRY_ETERNAL) {
      this.expiryTicks = ExpiryPolicy.ETERNAL;
    } else {
      this.expiryTicks = clock.toTicks(cfg.getExpireAfterWrite());
    }
    if (cfg.isRefreshAhead()) {
      if (buildContext.getConfig().getRefreshAheadPolicy() != null) {
        throw new IllegalArgumentException("User refreshAhead flag or policy but not both");
      }
      refreshAheadPolicy = (RefreshAheadPolicy<K, V, Object>) (Object) RefreshAheadPolicy.DEFAULT;
    } else {
      refreshAheadPolicy =
        (RefreshAheadPolicy<K, V, Object>)
        buildContext.createCustomization(buildContext.getConfig().getRefreshAheadPolicy());
    }
    sharpExpiry = cfg.isSharpExpiry();
    if (cfg.getTimerLag() == null) {
      timer = new DefaultTimer(clock, buildContext.createScheduler());
    } else {
      timer =
        new DefaultTimer(clock, buildContext.createScheduler(), clock.toTicks(cfg.getTimerLag()));
    }
    this.resiliencePolicy = resiliencePolicy;
  }

  @Override
  public long getTimerLagTicks() {
    return timer.getLagTicks();
  }

  @Override
  public void setTarget(TimerEventListener<K, V> target) {
    assert this.target == null;
    this.target = target;
  }

  @Override
  public void cancelAll() {
    timer.cancelAll();
  }

  @Override
  public void close(InternalCacheCloseContext closeContext) {
    closeContext.closeCustomization(resiliencePolicy, "resiliencePolicy");
    if (refreshAheadPolicy != null) {
      closeContext.closeCustomization(refreshAheadPolicy, "refreshAheadPolicy");
    }
    timer.close(closeContext);
  }

  @Override
  public long calculateExpiry(Entry<K, V> e, V value, long loadTime) {
    return calcExpiry(e.getKey(), value, loadTime, e, null, expiryTicks, sharpExpiry);
  }

  @Override
  public long limitExpiryTime(long now, long expiryTime) {
    return limitExpiryToMaxLinger(now, expiryTicks, expiryTime, sharpExpiry);
  }

  @Override
  public long suppressExceptionUntil(Entry<K, V> e, LoadExceptionInfo inf) {
    assert e.getException() == null;
    long pointInTime =
      resiliencePolicy.suppressExceptionUntil(e.getKey(), inf, e.getInspectionEntry());
    return Expiry.mixTimeSpanAndPointInTime(inf.getLoadTime(), expiryTicks, pointInTime);
  }

  @Override
  public long cacheExceptionUntil(Entry<K, V> e, LoadExceptionInfo inf) {
    long pointInTime = resiliencePolicy.retryLoadAfter(e.getKey(), inf);
    return Expiry.mixTimeSpanAndPointInTime(inf.getLoadTime(), expiryTicks, pointInTime);
  }

  /**
   * If we are about to start the timer, but discover that the entry is
   * expired already, we need to start the refresh task.
   * This will also start a refresh task, if the entry just was refreshed and it is
   * expired immediately. The refresh task will handle this and expire the entry.
   */
  long expiredEventuallyStartBackgroundRefresh(Entry<K, V> e, long expiryTime, boolean sharpExpiry) {
    if (refreshAheadPolicy != null) {
      e.setTask(new Tasks.RefreshTimerTask<K, V>().to(target, e, expiryTime));
      scheduleTask(0, e);
      return sharpExpiry ? Entry.EXPIRED_REFRESH_PENDING : Entry.DATA_VALID;
    }
    return Entry.EXPIRED;
  }

  /**
   * Calculate the needed timer value, which depends on the setting of
   * sharpExpiry and refreshAhead. It may happen that the timer is not
   * started, because the time is already passed. In this case
   * {@link Entry#EXPIRED} is returned. Callers need to check that and need to
   * remove the entry consequently from the cache.
   *
   * <p>Schedules refresh ahead event if time is earlier then expiry
   *
   * @param e          the entry
   * @param expiryTime expiry time with special values as defined in {@link ExpiryTimeValues}
   * @param refreshTime calculated refresh ahead time for policy
   * @return adjusted value for {@link Entry#setRawExpiry(long)}
   */
  @Override
  public long stopStartTimer(Entry<K, V> e, long expiryTime, long refreshTime) {
    assert Thread.holdsLock(e);
    if (expiryTime == ExpiryTimeValues.NEUTRAL) {
      long currentExpiry = e.getRawExpiry();
      if (currentExpiry == Entry.VIRGIN) {
        throw new IllegalArgumentException("neutral expiry not allowed for creation");
      }
      if (currentExpiry >= 0 && currentExpiry < Entry.DATA_VALID) {
        cancelExpiryTimer(e);
        return currentExpiry;
      }
      expiryTime = currentExpiry;
    }
    cancelExpiryTimer(e);
    if (expiryTime == ExpiryTimeValues.NOW) {
      return Entry.EXPIRED;
    }
    if (expiryTime == ExpiryTimeValues.ETERNAL) {
      return expiryTime;
    }
    long now = clock.ticks();
    long absExpiryTime = Math.abs(expiryTime);
    if (absExpiryTime <= now) {
      return refreshTime > 0 ?
        expiredEventuallyStartBackgroundRefresh(e, absExpiryTime, expiryTime < 0) :
        Entry.EXPIRED;
    }
    if (refreshTime > 0 && refreshTime <= absExpiryTime) {
      e.setTask(new Tasks.RefreshTimerTask<K, V>().to(target, e, absExpiryTime));
      scheduleTask(refreshTime, e);
    } else {
      e.setTask(new Tasks.ExpireTimerTask<K, V>().to(target, e, absExpiryTime));
      scheduleTask(absExpiryTime, e);
    }
    return expiryTime;
  }

  void scheduleTask(long t, Entry<K, V> e) {
    try {
      timer.schedule(e.getTask(), t);
    } catch (IllegalStateException ignore) {
    }
  }

  @SuppressWarnings("unchecked")
  public void cancelExpiryTimer(Entry<K, V> e) {
    assert Thread.holdsLock(e);
    Tasks<K, V> tsk = (Tasks<K, V>) e.getTask();
    if (tsk != null) {
      timer.cancel(tsk);
    }
    e.setTask(null);
  }

  @Override
  public long getExpiryAfterWriteTicks() {
    return expiryTicks;
  }

  @Override
  public boolean hasRefreshAheadPolicy() {
    return refreshAheadPolicy != null;
  }

  @Override
  public boolean isRefreshDue(Entry<K, V> e) {
    Object task = e.getTask();
    return task instanceof Tasks.RefreshTimerTask && ((TimerTask) task).isExecuted();
  }

  @Override
  public long calculateRefreshTime(RefreshAheadPolicy.RefreshContext<K, V, Object> loadContext) {
    if (refreshAheadPolicy == null) {
      return 0;
    }
    return toInternalRefreshTime(
      refreshAheadPolicy.refreshAheadTime(loadContext), loadContext.getExpiryTime());
  }

  @Override
  public long calculateRefreshTimeAfterException(
    LoadExceptionInfo<K, V> info, LoadContext<K, V, Object> loadContext) {
    if (refreshAheadPolicy == null) {
      return 0;
    }
    return toInternalRefreshTime(
      refreshAheadPolicy.refreshAheadTimeAfterException(loadContext, info), info.getUntil());
  }

  /**
   * Map the time returned by the policy to the internal refresh time, where 0 means no
   * refresh. A time after the expiry means no refresh. A time up to now, including 0 and
   * negative values, means an immediate refresh: 1 is a time in the past, so the timer
   * fires immediately.
   *
   * @param absExpiryTime the absolute expiry time
   */
  static long toInternalRefreshTime(long policyTime, long absExpiryTime) {
    if (policyTime > absExpiryTime || policyTime == ExpiryTimeValues.ETERNAL) {
      return 0;
    }
    return Math.max(policyTime, 1);
  }

  static <K, V> long calcExpiry(
    K key, V value, long now, CacheEntry<K, V> entry,
    ExpiryPolicy<K, V> policy, long configuredExpriy, boolean sharpExpiryEnabled) {
    assert configuredExpriy >= 0;
    assert !(value instanceof ExceptionWrapper);
    if (configuredExpriy == 0) {
      return 0;
    }
    if (policy != null) {
      assert entry == null || entry.getException() == null;
      long requestedExpiry = policy.calculateExpiryTime(key, value, now, entry);
      return limitExpiryToMaxLinger(now, configuredExpriy, requestedExpiry, sharpExpiryEnabled);
    }
    if (configuredExpriy < ExpiryPolicy.ETERNAL) {
      long t = configuredExpriy + now;
      if (t >= 0) {
        return t;
      }
    }
    return ExpiryPolicy.ETERNAL;
  }

  /**
   * Ignore the value of the expiry policy if later then the maximum expiry time.
   * If max linger takes over, we do not request sharp expiry.
   *
   * <p>The situation becomes messy if the point in time for the maximum expiry is
   * close to the requested expiry time and sharp expiry is requested. The expiry or
   * a reload (with refresh ahead) may come to late and overlap the expiry time. As
   * incomplete fix we use the safety gap, but if loaders are taking longer then the
   * safety gap a value becomes visible that should be expired. The solutions would
   * be to pass on two times from here: a refresh time and the point in time for sharp
   * expiry, and expiry correctly while a concurrent load is proceeding.
   */
  static long limitExpiryToMaxLinger(long now, long configuredExpiry, long requestedExpiry,
                                     boolean sharpExpiryEnabled) {
    if (sharpExpiryEnabled && requestedExpiry > ExpiryTimeValues.NOW
      && requestedExpiry < ExpiryPolicy.ETERNAL) {
      requestedExpiry = -requestedExpiry;
    }
    return Expiry.mixTimeSpanAndPointInTime(now, configuredExpiry, requestedExpiry);
  }

  /**
   * The policy gets the refresh time as returned by the policy, but not earlier than
   * the current time. An immediate refresh has the internal refresh time 1.
   */
  @Override
  public int calculateMinimumAccessCount(RefreshAheadPolicy.RefreshContext<K, V, Object> ctx,
                                         long refreshTime) {
    if (refreshAheadPolicy == null) {
      return 0;
    }
    return refreshAheadPolicy.minimumAccessCount(ctx, Math.max(refreshTime, ctx.getCurrentTime()));
  }

}
