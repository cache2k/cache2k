// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.core.log.Log;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Tuning of the eviction from environment variables, read once. A class of its own, so a
 * GraalVM native image initializes it at run time while the eviction classes are initialized
 * at build time, see {@code native-image.properties}: {@value #ENV_SKIP}, {@code on} or
 * {@code off}, off if unset; {@value #ENV_SEGMENT_PERCENT}, segments per inserting thread in
 * percent, see {@link #SEGMENT_PERCENT}.
 */
public final class EvictionTuning {

  public static final String ENV_SKIP = "CACHE2K_EVICTION_SKIP";

  /**
   * An insert that finds the lock of its segment busy skips the selection of victims and goes
   * ahead, see {@link AbstractEviction#SKIPPED}. Off: measured 2026-12-23 after the change to
   * the StampedLock, no gain with 4 threads, and the size went up to 16 entries above a limit
   * of 100. A tuning flag to measure it on more cores.
   */
  public static final boolean SKIP_WHEN_BUSY =
    onOff(System.getenv(ENV_SKIP), Log.getLog(EvictionTuning.class)::warn);

  public static final String ENV_SEGMENT_PERCENT = "CACHE2K_EVICTION_SEGMENT_PERCENT";

  public static final int DEFAULT_SEGMENT_PERCENT = 200;

  /**
   * Segments per inserting thread in percent: a segment splits while its share of the segments
   * is below the peak of the inserts in flight times this. Above 100, since hash routing does
   * not give each thread its own segment, threads still meet in a segment.
   */
  public static final int SEGMENT_PERCENT =
    percent(System.getenv(ENV_SEGMENT_PERCENT), Log.getLog(EvictionTuning.class)::warn);

  private EvictionTuning() { }

  static boolean onOff(@Nullable String value, Consumer<String> warn) {
    if (value == null || value.trim().isEmpty()) {
      return false;
    }
    if ("on".equalsIgnoreCase(value.trim())) {
      return true;
    }
    if (!"off".equalsIgnoreCase(value.trim())) {
      warn.accept(ENV_SKIP + "=" + value + " ignored, expected on or off");
    }
    return false;
  }

  static int percent(@Nullable String value, Consumer<String> warn) {
    if (value == null || value.trim().isEmpty()) {
      return DEFAULT_SEGMENT_PERCENT;
    }
    try {
      int v = Integer.parseInt(value.trim());
      if (v > 0) {
        return v;
      }
    } catch (NumberFormatException ignore) {
    }
    warn.accept(ENV_SEGMENT_PERCENT + "=" + value + " ignored, expected a positive number");
    return DEFAULT_SEGMENT_PERCENT;
  }

}
