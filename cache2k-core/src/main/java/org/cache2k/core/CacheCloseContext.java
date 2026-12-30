// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheException;
import org.cache2k.api.CacheManager;
import org.cache2k.core.internal.InternalCache;
import org.cache2k.core.internal.InternalCacheCloseContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Context of one cache close. The close is best effort: every part is closed, also when
 * closing another part failed. The exceptions are collected and thrown at the end by
 * {@link #throwIfFailed()}, so a failing customization does not leave the others open or the
 * cache registered at its manager.
 */
final class CacheCloseContext implements InternalCacheCloseContext {

  private final InternalCache<?, ?> cache;
  private final List<Throwable> exceptions = new ArrayList<>();

  CacheCloseContext(InternalCache<?, ?> cache) {
    this.cache = cache;
  }

  @Override
  public String getName() {
    return cache.getName();
  }

  @Override
  public CacheManager getCacheManager() {
    return cache.getCacheManager();
  }

  /**
   * Close the customization, an exception is collected.
   */
  @Override
  public void closeCustomization(Object customization, String name) {
    run(() -> cache.closeCustomization(customization, name));
  }

  /**
   * Run a step of the close, an exception is collected.
   */
  void run(Runnable step) {
    try {
      step.run();
    } catch (Throwable t) {
      exceptions.add(t);
    }
  }

  /**
   * Throw the first collected exception, the others are added as suppressed exceptions.
   */
  void throwIfFailed() {
    if (exceptions.isEmpty()) {
      return;
    }
    Throwable first = exceptions.get(0);
    for (int i = 1; i < exceptions.size(); i++) {
      first.addSuppressed(exceptions.get(i));
    }
    if (first instanceof RuntimeException) {
      throw (RuntimeException) first;
    }
    if (first instanceof Error) {
      throw (Error) first;
    }
    throw new CacheException("Exception during close (" + getName() + ")", first);
  }

}
