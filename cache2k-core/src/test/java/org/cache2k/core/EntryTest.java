// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.timing.TimerTask;
import org.cache2k.core.eviction.IdleStampClock;
import org.cache2k.api.operation.TimeReference;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static java.lang.Integer.MAX_VALUE;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
@SuppressWarnings({"rawtypes", "SynchronizationOnLocalVariableOrMethodParameter"})
@Category(FastTests.class)
public class EntryTest {

  @Test
  public void testLastModifiedStoresValue() {
    Entry e = new ObjKeyEntry();
    synchronized (e) {
      e.setModificationTime(4711);
      assertThat(e.getModificationTime()).isEqualTo(4711);
      e.setModificationTime(123456);
      assertThat(e.getModificationTime()).isEqualTo(123456);
    }
  }

  @Test
  public void testLastModified50YearsRange() {
    long millis50years = 50L * 365 * 24 * 60 * 60 * 1000;
    long t = System.currentTimeMillis() + millis50years;
    Entry e = new ObjKeyEntry();
    synchronized (e) {
      e.setModificationTime(t);
      assertThat(e.getModificationTime()).isEqualTo(t);
    }
  }

  /**
   * The full range is stored, it was 44 bits before.
   */
  @Test
  public void testLastModifiedMaxRange() {
    Entry e = new ObjKeyEntry();
    synchronized (e) {
      assertThat(e.getModificationTime()).as("not recorded").isEqualTo(0);
      e.setModificationTime(Long.MAX_VALUE);
      assertThat(e.getModificationTime()).isEqualTo(Long.MAX_VALUE);
    }
  }

  @Test
  public void notProcessingInitially() {
    Entry e = new ObjKeyEntry();
    assertThat(e.isProcessing()).isFalse();
    assertThat(e.toString(null)).doesNotContain("processing=");
  }

  /**
   * The owner of the processing stays at the head of the piggy back chain, when a piggy
   * back is added during processing. After processing a single timer task is stored
   * directly again.
   */
  @Test
  public void processingOwnerStaysAtHead() {
    Entry e = new ObjKeyEntry();
    TimerTask task = new TimerTask() {
      @Override
      protected void action() { }
    };
    synchronized (e) {
      e.setTask(task);
      Entry.ProcessingOwner owner = e.startProcessing(Entry.PROCESSING_LOAD);
      assertThat(e.isProcessing()).isTrue();
      assertThat(e.toString(null)).contains("processing=load");
      assertThat(e.getEntryAction()).as("marker, no action").isNull();
      e.setRefreshAheadPolicyData("data");
      assertThat(e.isProcessing()).isTrue();
      assertThat(e.getTask()).isSameAs(task);
      e.processingDone(owner);
      assertThat(e.isProcessing()).isFalse();
      assertThat(e.toString(null)).doesNotContain("processing=");
      assertThat(e.getTask()).isSameAs(task);
      assertThat(e.getRefreshAheadPolicyData()).isEqualTo("data");
    }
    Entry e2 = new ObjKeyEntry();
    synchronized (e2) {
      e2.setTask(task);
      Entry.ProcessingOwner owner = e2.startProcessing(Entry.PROCESSING_COMPUTE);
      assertThat(e2.isProcessingBy(owner)).isTrue();
      e2.processingDone(owner);
      assertThat(e2.isProcessingBy(owner)).isFalse();
      assertThat(e2.getTask()).isSameAs(task);
    }
  }

  /**
   * Only the owner ends its processing: after a failure the abort must not end the
   * processing another thread started in between.
   */
  @Test
  public void ensureAbortOnlyByOwner() {
    Entry e = new ObjKeyEntry();
    Entry.ProcessingOwner first;
    Entry.ProcessingOwner second;
    synchronized (e) {
      first = e.startProcessing(Entry.PROCESSING_LOAD);
      e.processingDone(first);
      second = e.startProcessing(Entry.PROCESSING_LOAD);
    }
    e.ensureAbort(first, false);
    synchronized (e) {
      assertThat(e.isProcessingBy(second)).as("foreign processing untouched").isTrue();
    }
    e.ensureAbort(second, true);
    synchronized (e) {
      assertThat(e.isProcessing()).as("finished, nothing to abort").isTrue();
    }
    e.ensureAbort(second, false);
    synchronized (e) {
      assertThat(e.isProcessing()).isFalse();
    }
  }

  /**
   * Removed while processing, by its owner as its last step: gone at once, the removal ends
   * the processing and drops the piggy backs, the owner finds the processing ended.
   */
  @Test
  public void goneWhileProcessing() {
    Entry e = new ObjKeyEntry();
    synchronized (e) {
      assertThat(e.isGone()).isFalse();
      Entry.ProcessingOwner owner = e.startProcessing(Entry.PROCESSING_LOAD);
      e.setRefreshAheadPolicyData("data");
      e.setGone();
      assertThat(e.isGone()).isTrue();
      assertThat(e.isProcessing()).isFalse();
      assertThat(e.getRefreshAheadPolicyData()).isNull();
      e.processingDone(owner);
      assertThat(e.isGone()).isTrue();
      assertThat(e.isProcessingBy(owner)).isFalse();
      assertThat(e.toString()).contains("gone");
    }
  }

  /**
   * Cancelling the timer of a removed entry does nothing.
   */
  @Test
  public void setTaskNullOnGoneEntry() {
    Entry e = new ObjKeyEntry();
    synchronized (e) {
      e.setGone();
      e.setTask(null);
      assertThat(e.isGone()).isTrue();
      assertThat(e.getTask()).isNull();
    }
  }

  @Test
  public void gone() {
    Entry e = new ObjKeyEntry();
    synchronized (e) {
      e.setGone();
      assertThat(e.isGone()).isTrue();
      assertThat(e.getTask()).isNull();
    }
  }

  /**
   * Sharp expiry: the time is kept in a wrapper around the value and checked when reading.
   */
  @Test
  public void sharpExpiry() {
    long[] now = {1000};
    TimeReference clock = new TimeReference.Milliseconds() {
      @Override
      public long ticks() { return now[0]; }
    };
    Entry e = new ObjKeyEntry();
    synchronized (e) {
      assertThat(e.isVirgin()).isTrue();
      assertThat(e.getRawExpiry()).isEqualTo(Entry.VIRGIN);
      assertThat(e.hasFreshData(clock)).isFalse();
      assertThat(e.getFreshUntil()).isEqualTo(0);
      e.setValueAndRawExpiry("value", -2000);
      assertThat(e.isVirgin()).isFalse();
      assertThat(e.getRawExpiry()).isEqualTo(-2000);
      assertThat(e.getExpiryTime()).isEqualTo(2000);
      assertThat(e.getFreshUntil()).isEqualTo(2000);
      assertThat(e.getValueOrWrapper()).isEqualTo("value");
      assertThat(e.getValue()).isEqualTo("value");
      assertThat(e.isDataAvailable()).isTrue();
      assertThat(e.hasFreshData(clock)).isTrue();
      assertThat(Entry.freshValueOrWrapper(e.getRawValueOrWrapper(), clock)).isEqualTo("value");
      now[0] = 2000;
      assertThat(e.hasFreshData(clock)).isFalse();
      assertThat(Entry.freshValueOrWrapper(e.getRawValueOrWrapper(), clock)).isNull();
      now[0] = 1000;
      e.setValueOrWrapper("other");
      assertThat(e.getRawExpiry()).as("sharp expiry kept").isEqualTo(-2000);
      assertThat(e.getValueOrException()).isEqualTo("other");
      assertThat(e.toString()).contains("nextRefreshTime(sharp)");
      e.setRawExpiry(ExpiryTimeValues.ETERNAL);
      assertThat(e.getRawExpiry()).isEqualTo(Long.MAX_VALUE);
      assertThat(e.getFreshUntil()).isEqualTo(Long.MAX_VALUE);
      assertThat(Entry.freshValueOrWrapper(e.getRawValueOrWrapper(), clock)).isEqualTo("other");
      assertThat(e.hasFreshData(clock)).isTrue();
      assertThat(e.getValueOrWrapper()).isEqualTo("other");
    }
  }

  /**
   * A virgin entry holds {@code null} and is not fresh. The state wrappers are value wrappers,
   * so a read needs one type check for a plain value.
   */
  @Test
  public void virginAndStateWrappers() {
    Entry e = new ObjKeyEntry();
    assertThat(e.getRawValueOrWrapper()).isNull();
    assertThat(e.isVirgin()).isTrue();
    assertThat(e.isDataAvailable()).isFalse();
    assertThat(e.hasFreshData(TimeReference.DEFAULT)).isFalse();
    assertThat(Entry.freshValueOrWrapper(null, TimeReference.DEFAULT)).isNull();
    synchronized (e) {
      e.setValueAndRawExpiry("value", Entry.EXPIRED);
      Object v = e.getRawValueOrWrapper();
      assertThat(v).isInstanceOf(ValueWrapper.class);
      assertThat((Object) HeapCache.returnValue(v)).isEqualTo("value");
    }
  }

  /**
   * Expired data is kept in a wrapper, also when the value is replaced.
   */
  @Test
  public void expiredState() {
    TimeReference clock = TimeReference.DEFAULT;
    Entry e = new ObjKeyEntry();
    synchronized (e) {
      e.setValueAndRawExpiry("value", Entry.EXPIRED);
      assertThat(e.getRawExpiry()).isEqualTo(Entry.EXPIRED);
      assertThat(e.isExpiredState()).isTrue();
      assertThat(e.isExpiredRefreshPending()).isFalse();
      assertThat(e.isDataAvailable()).isFalse();
      assertThat(e.isVirgin()).isFalse();
      assertThat(e.hasFreshData(clock)).isFalse();
      assertThat(e.getFreshUntil()).isEqualTo(0);
      assertThat(Entry.freshValueOrWrapper(e.getRawValueOrWrapper(), clock)).isNull();
      assertThat(e.getExpiryTime()).isEqualTo(ExpiryTimeValues.NEUTRAL);
      e.setValueOrWrapper("other");
      assertThat(e.isExpiredState()).as("state kept").isTrue();
      assertThat(e.getValueOrWrapper()).isEqualTo("other");
      e.setRawExpiry(Entry.EXPIRED_REFRESH_PENDING);
      assertThat(e.getRawExpiry()).isEqualTo(Entry.EXPIRED_REFRESH_PENDING);
      assertThat(e.isExpiredState()).isFalse();
      assertThat(e.isExpiredRefreshPending()).isTrue();
      assertThat(e.toString()).contains("state=5");
      assertThat(e.getValueOrWrapper()).isEqualTo("other");
    }
  }

  @Test
  public void testHot() {
    Entry e = new ObjKeyEntry();
    assertThat(e.isHot()).isFalse();
    e.setHot(true);
    assertThat(e.isHot()).isTrue();
    e.setHot(false);
    assertThat(e.isHot()).isFalse();
  }

  /**
   * Just check that toString is producing no exception on empty entry.
   */
  @Test
  public void virginToString() {
    Entry e = new ObjKeyEntry();
    e.toString();
  }

  @Test
  public void timeSpan32Bit() {
    int days = MAX_VALUE
      / 1000
      / 60
      / 60
      / 24;
    assertThat(days).isEqualTo(24);
  }

  @Test
  public void idleStamp() {
    Entry e = new ObjKeyEntry();
    assertThat(e.hasIdleStamp()).isFalse();
    e.setIdleStamp(IdleStampClock.MASK);
    assertThat(e.hasIdleStamp()).isTrue();
    assertThat(e.getIdleStamp()).isEqualTo(IdleStampClock.MASK);
    e.setHot(true);
    e.setCompressedWeight(0xffff);
    assertThat(e.getIdleStamp()).isEqualTo(IdleStampClock.MASK);
    assertThat(e.hasIdleStamp()).isTrue();
    assertThat(e.isHot()).isTrue();
    assertThat(e.getCompressedWeight()).isEqualTo(0xffff);
    e.setIdleStamp(1);
    assertThat(e.getIdleStamp()).isEqualTo(1);
    e.clearIdleStamp();
    assertThat(e.hasIdleStamp()).isFalse();
    assertThat(e.isHot()).isTrue();
    assertThat(e.getCompressedWeight()).isEqualTo(0xffff);
  }

  /**
   * A key whose hash code differs from the stored hash code was mutated after the insert.
   */
  @Test
  public void keyMutationInToString() {
    Cache<Object, Object> cache = Cache2kBuilder.forUnknownTypes().build();
    try {
      HeapCache<Object, Object> hc = cache.requestInterface(HeapCache.class);
      String key = "key";
      Entry<Object, Object> e = new ObjKeyEntry<>(key, HeapCache.spreadHash(key.hashCode()));
      assertThat(e.toString(hc)).doesNotContain("keyMutation");
      e = new ObjKeyEntry<>(key, HeapCache.spreadHash(key.hashCode()) + 1);
      assertThat(e.toString(hc)).contains("keyMutation=true");
    } finally {
      cache.close();
    }
  }

  /**
   * The integrity checks of the cyclic replacement list detect a broken link instead of
   * failing with a {@code NullPointerException}.
   */
  @Test
  public void cyclicListIntegrity() {
    assertThat(Entry.getCyclicListEntryCount(null)).isEqualTo(0);
    assertThat(Entry.checkCyclicListIntegrity(null)).isTrue();
    Entry head = Entry.insertIntoTailCyclicList(null, new ObjKeyEntry());
    head = Entry.insertIntoTailCyclicList(head, new ObjKeyEntry());
    head = Entry.insertIntoTailCyclicList(head, new ObjKeyEntry());
    assertThat(Entry.getCyclicListEntryCount(head)).isEqualTo(3);
    assertThat(Entry.checkCyclicListIntegrity(head)).isTrue();
    Entry second = head.next;
    Entry third = second.next;
    third.prev = head;
    assertThat(Entry.checkCyclicListIntegrity(head)).as("wrong back link").isFalse();
    third.prev = second;
    second.next = null;
    assertThat(Entry.checkCyclicListIntegrity(head)).as("open list").isFalse();
    assertThat(Entry.getCyclicListEntryCount(head)).as("open list, negative count").isEqualTo(-2);
  }

}
