// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.util;

import org.cache2k.api.CacheException;
import org.cache2k.api.CacheManager;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.ServiceLoader;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;

/**
 * A set of utility stuff we need often.
 *
 * @author Jens Wilke
 */
public class Util {

  private Util() { }

  public static final String NAME_SEPARATOR = ":";

  public static String compactFullName(CacheManager mgr, String cacheName) {
    if (!CacheManager.STANDARD_DEFAULT_MANAGER_NAME.equals(mgr.getName())) {
      return mgr.getName() + NAME_SEPARATOR + cacheName;
    }
    return cacheName;
  }

  public static String formatTime(Instant t) {
    LocalDateTime ldt = t.atZone(ZoneId.systemDefault()).toLocalDateTime();
    return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(ldt);
  }

  public static <T> T resolveSingleProvider(Class<T> spiClass, Supplier<T> fallback) {
    Iterator<T> it = ServiceLoader.load(spiClass).iterator();
    if (it.hasNext()) {
      return it.next();
    }
    return fallback.get();
  }

  /**
   * Wait for an async task, making it synchronous again. Future version
   * will do more asynchronously.
   */
  public static void waitFor(CompletableFuture<Void> future) {
    if (future == null) { return; }
    try {
      future.get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (ExecutionException e) {
      throw new CacheException(e);
    }
  }

}
