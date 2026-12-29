// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.DataAware;
import org.jspecify.annotations.Nullable;

import java.util.function.LongPredicate;

/**
 * Keeps the content of evicted entries, so a later operation on the key restores it instead of
 * loading it. The evicted entry stays in the hash table as a stub without data, see
 * {@code Entry.isStub()}, the cache does the rest: it finds the stub, restores it and drops it,
 * see {@code ColdStorageSupport}. Configured with {@code InternalConfig.Builder.coldStorage}.
 *
 * <p>One storage per eviction segment, it follows the segment when it splits or merges. Every
 * call happens with the lock of the segment held, so the storage needs no synchronization of its
 * own.
 *
 * <p><b>Addresses.</b> {@link #add} returns an address that the cache keeps in the stub. It
 * may be a position in a byte buffer, the storage need not check it, so the cache passes only
 * valid addresses and gives each back at most once, then the storage may reuse it:
 * <ul>
 *   <li>{@link #take}: the stub is restored, also when the content is gone or expired.</li>
 *   <li>{@link #release}: no stub holds the address any more. Either a write on the stub that does
 *   not read the old content, e.g. a put, or the cache dropped the stub for a drop entry, then
 *   only an address above 0.</li>
 *   <li>{@link #clear}: all at once, the hash table is gone.</li>
 * </ul>
 *
 * <p><b>Drops.</b> A storage that wants space back, or that lost content, puts the key and the
 * stored hash code into its drop queue. The cache takes the entries ({@link #takeDrops}) and
 * drops the stub of the key, if it has one, then releases the address of the stub, if it is
 * above 0. A storage that freed the content already when it queued the drop, or that finds its
 * content by the key, returns addresses of 0 or below and gets no release for a drop. A key
 * restored and evicted again before its drop entry ran loses its new content: a later miss,
 * nothing freed twice. {@link #split} and {@link #merge} keep the addresses of the content they
 * move valid.
 *
 * @author Jens Wilke
 */
public interface ColdStorage<K, V> extends DataAware<K, V> {

  /**
   * Keep the content of the entry that is evicted: key, stored hash code, raw value, raw expiry
   * and hot and weight. The entry still has its data, it becomes a stub after.
   *
   * @param maxSize the maximum size of the segment now, it may change with the capacity
   * @return the address of the content
   */
  int add(EntryData<K, V> e, long maxSize);

  /**
   * Returned by {@link #take} if the content is gone. Content in the storage always had data,
   * so its raw expiry is never this value, see {@code Entry.VIRGIN}.
   */
  long GONE = 0;

  /**
   * Pass the content at the address to the callback, the address is free afterwards. A storage with
   * slot objects calls {@link Restore#restore(EntryData, EntryData)} and may reuse the slot after
   * the callback returns, one without objects calls the other method with the decoded content.
   *
   * @param stub passed back to the callback as is
   * @return the raw expiry of the content, as passed to the callback, or {@link #GONE}, then
   *         the callback is not called. The cache starts the timer with it after its locks, so
   *         the callback needs no state.
   */
  long take(EntryData<K, V> stub, int address, Restore<K, V> restore);

  /**
   * Keys whose stubs are to drop, see the class description.
   *
   * @param max at most this many, so the drops spread over many evictions
   * @return {@code null} if there is none
   */
  @Nullable Drops<K> takeDrops(int max);

  /**
   * No stub holds the address any more: the storage frees the content, if it still has it, and
   * may reuse the address. Key and stored hash code are those of the content.
   */
  void release(@Nullable K key, long storedHashCode, int address);

  /**
   * All content goes away, for {@code removeAll()}: every key goes into the drop queue, the
   * stubs are dropped by later evictions.
   */
  void dropAll();

  /** Forget everything and free all addresses, the hash table was cleared and has no stubs */
  void clear();

  /**
   * State for diagnostics. Must not keep content alive, e.g. not read a reference during a
   * concurrent marking of the garbage collector.
   */
  String describe();

  /**
   * The segment splits: the content and the drop queue entries of the keys for which the test is
   * true move into the returned storage, for the new segment, with their addresses. The cache
   * passes the test that moves the entries, on the stored hash code. Both segment locks are
   * held.
   *
   * @param maxSizeOfNew the maximum size of the new segment
   */
  ColdStorage<K, V> split(LongPredicate movesToNew, long maxSizeOfNew);

  /**
   * The segment merges with another one: the content and the drop queue entries of the other
   * storage move into this one, with their addresses, the other is empty afterwards. Both segment
   * locks are held.
   *
   * @param maxSize the maximum size of the merged segment
   */
  void merge(ColdStorage<K, V> other, long maxSize);

  /**
   * Implemented by the cache: puts the content back into the stub, unless it expired, then the
   * cache drops the stub after take. Called within {@link #take}, with the locks of the entry, of
   * its hash table segment and of the eviction segment held. The stub is passed back as given to
   * take, so one object without state serves all calls.
   */
  interface Restore<K, V> extends DataAware<K, V> {

    /** The content as an object of the storage, e.g. a slot it reuses after the call */
    void restore(EntryData<K, V> stub, EntryData<K, V> content);

    /**
     * The content decoded, from a storage without objects. Key and stored hash code are those of
     * the stub.
     */
    void restore(EntryData<K, V> stub, Object rawValueOrWrapper, long rawExpiry,
                 int hotAndWeight);

  }

  /** Entries of the drop queue, see {@link #takeDrops(int)} */
  interface Drops<K> {

    int size();

    @Nullable K getKeyObj(int i);

    long getStoredHashCode(int i);

  }

  /**
   * Creates the storage of an eviction segment. Generic in the method, so a configuration
   * without types serves caches of any type.
   */
  interface Factory {

    /** @param maxSize the maximum size of the segment */
    <K, V> ColdStorage<K, V> create(long maxSize);

  }

}
