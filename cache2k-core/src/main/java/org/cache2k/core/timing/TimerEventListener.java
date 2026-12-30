// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

import org.cache2k.core.Entry;
import org.cache2k.core.internal.InternalCache;

/**
 * Notifications from the {@link Timing} to the {@link InternalCache} upon timer
 * events. This interface is part of {@link InternalCache} at the moment, but maybe better
 * separated in the future.
 *
 * @author Jens Wilke
 */
public interface TimerEventListener<K, V> {

  /**
   * Designation of target for logging and exceptions.
   */
  String getName();

  /**
   * Called by the timer when an entry is expired or before actual expiry
   * when the entry needs to switch into sharp expiry mode. The actual action
   * to be performed is detected by checking the {@link Entry#getRawExpiry()}
   *
   * @param task timer task as returned by {@link Entry#getTask} to check whether
   *             the timer task is still valid after we obtained the entry lock
   */
  void timerEventExpireEntry(Entry<K, V> e, Object task);

  /**
   * The entry should be refreshed.
   *
   * @param e see {@link #timerEventExpireEntry(Entry, Object)}
   * @param task see {@link #timerEventExpireEntry(Entry, Object)}
   */
  void timerEventRefresh(Entry<K, V> e, Object task);

}
