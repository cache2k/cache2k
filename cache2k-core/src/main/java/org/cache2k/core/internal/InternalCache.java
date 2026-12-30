// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.internal;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheEntry;
import org.cache2k.api.config.CacheType;
import org.cache2k.core.ConcurrentMapWrapper;
import org.cache2k.core.eviction.Eviction;
import org.cache2k.core.operation.ExaminationEntry;
import org.cache2k.core.timing.TimerEventListener;
import org.cache2k.core.log.Log;
import org.cache2k.core.timing.Timing;
import org.cache2k.api.operation.TimeReference;

/**
 * Interface to extended cache functions for the internal components.
 *
 * @author Jens Wilke
 */
public interface InternalCache<K, V>
  extends Cache<K, V>, TimerEventListener<K, V>, InternalCacheCloseContext {

  CommonMetrics getCommonMetrics();

  /** used from the cache manager */
  Log getLog();

  CacheType getKeyType();

  CacheType getValueType();

  /** used from the cache manager for shutdown */
  void cancelTimerJobs();

  /**
   * Return cache statistic counters. This method is intended for regular statistics polling.
   * No extensive locking is performed to extract a consistent set of counters.
   */
  InternalCacheInfo getInfo();

  /**
   * Generate fresh statistics within a global cache lock. This version is used by internal
   * consistency tests. This method is not intended to be called at high frequencies or
   * for attaching monitoring or logging. Use the {@link #getInfo} method for requesting
   * information for monitoring.
   */
  InternalCacheInfo getConsistentInfo();

  String getEntryState(K key);

  /**
   * This method is used for {@link ConcurrentMapWrapper#size()}
   */
  long getTotalEntryCount();

  void logAndCountInternalException(String s, Throwable t);

  /**
   * Time reference for the cache.
   */
  TimeReference getClock();

  CacheEntry<K, V> returnCacheEntry(ExaminationEntry<K, V> e);

  boolean isWeigherPresent();

  boolean isLoaderPresent();

  boolean isDisabled();

  void setDisabled(boolean f);

  Eviction getEviction();

  Timing getTiming();

  TimeReference getTimeReference();

  /**
   * Cache used by user, eventually wrapped. Only available in WiredCache for
   * event processing.
   */
  default Cache<K, V> getUserCache() { throw new UnsupportedOperationException(); }

  /**
   * Cache checks its internal integrity. This is a expansive operation because it
   * may traverse all cache entries. Used for testing.
   *
   * @throws IllegalStateException if integrity problem is found
   */
  void checkIntegrity();

  String getQualifiedName();

}
