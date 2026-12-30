// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.util;

import org.cache2k.api.io.CacheLoader;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * @author Jens Wilke
 */
public abstract class CacheSourceForTesting<K, V> implements CacheLoader<K, V> {

  private final AtomicInteger callCount = new AtomicInteger();

  protected final void incrementLoadCalledCount() {
    callCount.incrementAndGet();
  }

  public final int getLoaderCalledCount() {
    return callCount.intValue();
  }

}
