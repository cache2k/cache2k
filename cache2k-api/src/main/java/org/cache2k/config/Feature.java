// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.config;

/**
 * Features need to properly implement {@code equals()} and {@code hashCode()}
 *
 * @author Jens Wilke
 */
public interface Feature {

  /**
   * The feature enables itself by augmenting the cache config.
   * Called when {@link org.cache2k.Cache2kBuilder#build} is called
   * before the actual cache creation.
   */
  <K, V> void enlist(CacheBuildContext<K, V> ctx);

}
