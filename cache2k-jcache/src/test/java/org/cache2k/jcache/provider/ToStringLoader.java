// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import org.cache2k.api.io.CacheLoader;

/**
 * Loader for testing that converts the integer key to a string.
 */
public class ToStringLoader implements CacheLoader<Integer, String> {

  @Override
  public String load(final Integer key) throws Exception {
    return Integer.toString(key);
  }

}
