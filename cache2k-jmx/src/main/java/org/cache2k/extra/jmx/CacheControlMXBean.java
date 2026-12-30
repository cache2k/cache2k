// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.jmx;

import org.cache2k.api.operation.CacheOperation;
import org.cache2k.api.operation.CacheInfo;

import java.util.Date;

/**
 * Combined interface of basic cache information and cache control.
 * Mirrors the functions of {@link org.cache2k.api.operation.CacheControl}
 *
 * @author Jens Wilke
 */
public interface CacheControlMXBean {

  /**
   * @see CacheInfo#getName()
   */
  String getName();

  /**
   * @see CacheInfo#getManagerName()
   */
  String getManagerName();

  /**
   * @see CacheInfo#getKeyType()
   */
  String getKeyType();

  /**
   * @see CacheInfo#getValueType()
   */
  String getValueType();

  /**
   * @see CacheInfo#getSize()
   */
  long getSize();

  /**
   * @see CacheInfo#getEntryCapacity()
   */
  long getEntryCapacity();

  /**
   * @see CacheInfo#getMaximumWeight()
   */
  long getMaximumWeight();

  /**
   * @see CacheInfo#getTotalWeight()
   */
  long getTotalWeight();

  /**
   * @see CacheInfo#getCapacityLimit()
   */
  long getCapacityLimit();

  /**
   * @see CacheInfo#getImplementation()
   */
  String getImplementation();

  /**
   * @see CacheInfo#isLoaderPresent()
   */
  boolean isLoaderPresent();

  /**
   * @see CacheInfo#isWeigherPresent()
   */
  boolean isWeigherPresent();

  /**
   * @see CacheInfo#isStatisticsEnabled()
   */
  boolean isStatisticsEnabled();

  /**
   * @see CacheInfo#getCreatedTime()
   */
  Date getCreatedTime();

  /**
   * @see CacheInfo#getClearedTime()
   */
  Date getClearedTime();

  /**
   * @see CacheOperation#clear()
   */
  void clear();

  /**
   * @see CacheOperation#changeCapacity(long)()
   */
  void changeCapacity(long entryCountOrWeight);

}
