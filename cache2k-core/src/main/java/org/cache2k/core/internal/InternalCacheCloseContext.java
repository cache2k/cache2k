// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.internal;

import org.cache2k.api.CacheManager;

/**
 * Used to know cache and manager name during close for logging and throwing exceptions.
 * Also provided {@link #closeCustomization(Object, String)} to optionally close
 * a customization. Components using this implement {@link NeedsClose}
 *
 * @see NeedsClose
 * @author Jens Wilke
 */
public interface InternalCacheCloseContext {

  /**
   * The cache name
   */
  String getName();

  /**
   * The cache manager
   */
  CacheManager getCacheManager();

  /**
   * Call close on the customization if the {@link AutoCloseable} interface
   * is implemented
   *
   * @param name Name of customization like "expiryPolicy". This is used when an exception
   *             happens upon close.
   */
  void closeCustomization(Object customization, String name);

}
