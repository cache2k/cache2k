// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.core.log.Log;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.locks.StampedLock;
import java.util.function.Consumer;

/**
 * Lock of an eviction segment: the write lock of a {@link StampedLock}, not reentrant. The
 * lock state is a field of this object, so counters kept here by the lock holder are on the
 * line the acquisition has written already.
 *
 * <p>The owning thread is only kept with assertions enabled, so that nothing is written for it
 * in production. A second acquisition by the same thread fails with an {@link AssertionError}
 * instead of hanging.
 *
 * <p>Environment variable {@value #ENV_SKIP}: {@code on} or {@code off}, off if unset. Read once,
 * initialized at run time in a GraalVM native image, see {@code native-image.properties}.
 */
public final class EvictionLock extends StampedLock {

  public static final String ENV_SKIP = "CACHE2K_EVICTION_SKIP";

  /**
   * An insert that finds the lock of its segment busy skips the selection of victims and goes
   * ahead, see {@link AbstractEviction#SKIPPED}. Off: measured 2026-12-23 after the change to
   * this lock, no gain with 4 threads, and the size went up to 16 entries above a limit of 100.
   * A tuning flag to measure it on more cores.
   */
  public static final boolean SKIP_WHEN_BUSY =
    onOff(System.getenv(ENV_SKIP), Log.getLog(EvictionLock.class)::warn);

  private Thread owner;
  /** Inserts between their selection and their end, see {@link #insertStarted()} */
  private int inFlight;
  private int peakInFlight;

  public void lock() {
    assert owner != Thread.currentThread() : "eviction lock is not reentrant";
    writeLock();
    assert setOwner();
  }

  /**
   * Acquire the lock if it is free.
   */
  public boolean tryLock() {
    if (tryWriteLock() == 0) {
      return false;
    }
    assert setOwner();
    return true;
  }

  public void unlock() {
    assert clearOwner();
    tryUnlockWrite();
  }

  /**
   * An insert starts in the selection of its segment. The peak is the number of threads that
   * inserted in the segment at the same time, independent of the core count and of collisions.
   */
  void insertStarted() {
    assert isHeldByCurrentThread();
    if (++inFlight > peakInFlight) {
      peakInFlight = inFlight;
    }
  }

  /** The insert ended, by its submit or without one */
  void insertDone() {
    assert isHeldByCurrentThread();
    inFlight--;
    assert inFlight >= 0;
  }

  int getInFlight() { return inFlight; }

  int getPeakInFlight() { return peakInFlight; }

  /**
   * For assertions only: without assertions enabled the owner is not kept and this is always
   * false.
   */
  public boolean isHeldByCurrentThread() {
    return owner == Thread.currentThread();
  }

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

  private boolean setOwner() {
    owner = Thread.currentThread();
    return true;
  }

  private boolean clearOwner() {
    assert owner == Thread.currentThread() : "unlock by the owner";
    owner = null;
    return true;
  }

}
