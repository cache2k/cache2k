// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.core.Entry;
import org.cache2k.core.IntegrityState;
import org.cache2k.core.internal.InternalCacheCloseContext;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Delegates all eviction interaction.
 *
 * @author Jens Wilke
 */
public abstract class DelegatingEviction implements Eviction {

  protected abstract Eviction delegate();

  @Override
  public int getPeakInFlightWithoutLock() {
    return delegate().getPeakInFlightWithoutLock();
  }

  @Override
  public void close(InternalCacheCloseContext closeContext) {
    delegate().close(closeContext);
  }

  @Override
  public boolean submitWithoutTriggeringEviction(Entry e, Object pendingEviction) {
    return delegate().submitWithoutTriggeringEviction(e, pendingEviction);
  }

  @Override
  public void completeEviction(int hashCodeHint, Object pendingEviction) {
    delegate().completeEviction(hashCodeHint, pendingEviction);
  }

  @Override
  public void removeWithoutTriggeringEviction(Entry e, int reason) {
    delegate().removeWithoutTriggeringEviction(e, reason);
  }

  @Override
  public boolean hasColdStorage() {
    return delegate().hasColdStorage();
  }

  @Override
  public <K, V> long restoreFromColdStorage(Entry<K, V> stub,
                                            ColdStorage.Restore<K, V> restore, int clearCount) {
    return delegate().restoreFromColdStorage(stub, restore, clearCount);
  }

  @Override
  public <K, V> boolean releaseStub(Entry<K, V> stub, int clearCount) {
    return delegate().releaseStub(stub, clearCount);
  }

  @Override
  public long getStubCount() {
    return delegate().getStubCount();
  }

  @Override
  public void releaseFromColdStorage(@Nullable Object key, long hashCode, int address,
                                     int clearCount) {
    delegate().releaseFromColdStorage(key, hashCode, address, clearCount);
  }

  @Override
  public void dropColdStorage() {
    delegate().dropColdStorage();
  }

  @Override
  public boolean updateWeight(Entry e) {
    return delegate().updateWeight(e);
  }

  @Override
  public Object evictEventuallyBeforeInsertOnSegment(int hashCodeHint) {
    return delegate().evictEventuallyBeforeInsertOnSegment(hashCodeHint);
  }

  @Override
  public void evictEventuallyBeforeInsert() {
    delegate().evictEventuallyBeforeInsert();
  }

  @Override
  public void evictEventually() {
    delegate().evictEventually();
  }

  @Override
  public long evictIdleEntries(int maxScan, int stamp) {
    return delegate().evictIdleEntries(maxScan, stamp);
  }

  @Override
  public void updateIdleScanClock(int stamp) {
    delegate().updateIdleScanClock(stamp);
  }

  @Override
  public Eviction getSegment(int intHash) {
    return delegate().getSegment(intHash);
  }

  @Override
  public Eviction[] getSegments() {
    return delegate().getSegments();
  }

  @Override
  public long removeAll() {
    return delegate().removeAll();
  }

  @Override
  public <T> T runLocked(Supplier<T> j) {
    return delegate().runLocked(j);
  }

  @Override
  public void checkIntegrity(IntegrityState integrityState) {
    delegate().checkIntegrity(integrityState);
  }

  @Override
  public EvictionMetrics getMetrics() {
    return delegate().getMetrics();
  }

  @Override
  public EvictionMetrics getMetricsLocked() {
    return delegate().getMetricsLocked();
  }

  @Override
  public String toStringLocked() {
    return delegate().toStringLocked();
  }

  @Override
  public boolean isWeigherPresent() {
    return delegate().isWeigherPresent();
  }

  @Override
  public void changeCapacity(long entryCountOrWeight) {
    delegate().changeCapacity(entryCountOrWeight);
  }

  @Override
  public String toString() {
    return delegate().toString();
  }

}
