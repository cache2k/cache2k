// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.api.CacheClosedException;
import org.cache2k.core.Entry;

/**
 * @author Jens Wilke
 */
public abstract class Tasks<K, V> extends TimerTask {

  private Entry<K, V> entry;
  private TimerEventListener<K, V> target;
  private long expiryTime;

  /**
   * @param expiryTime the expiry time of the entry, which is kept here instead of the entry
   */
  Tasks<K, V> to(TimerEventListener<K, V> target, Entry<K, V> e, long expiryTime) {
    assert target != null;
    assert expiryTime > 0;
    this.target = target;
    entry = e;
    this.expiryTime = expiryTime;
    return this;
  }

  /**
   * Expiry time of the entry, for a refresh task later than the scheduled time.
   */
  public long getExpiryTime() {
    return expiryTime;
  }

  /**
   * Null out references to avoid mem leaks, when timer is cancelled.
   * Only null if cancel is successful, since execution might go on
   * in parallel.
   */
  @Override
  protected boolean cancel() {
    if (super.cancel()) {
      target = null;
      entry = null;
      return true;
    }
    return false;
  }

  protected TimerEventListener<K, V> getTarget() {
    return target;
  }

  protected Entry<K, V> getEntry() {
    return entry;
  }

  public abstract void fire();

  protected final void action() {
    assert target != null;
    assert entry != null;
    try {
      fire();
    } catch (CacheClosedException ignore) {
    } catch (Throwable t) {
      throw new RuntimeException("Exception in event processing," +
        " for cache: " + getTarget().getName(), t);
    }
  }

  static class RefreshTimerTask<K, V> extends Tasks<K, V> {
    public void fire() {
      getTarget().timerEventRefresh(getEntry(), this);
    }
  }

  static class ExpireTimerTask<K, V> extends Tasks<K, V> {
    public void fire() {
      getTarget().timerEventExpireEntry(getEntry(), this);
    }
  }

}
