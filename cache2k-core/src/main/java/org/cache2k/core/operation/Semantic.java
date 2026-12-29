// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.operation;

/**
 * Defines the semantic of a cache operation based on Java code that examines the
 * cached entry and calls {@link Progress} for instructing the cache what needs to be done.
 *
 * @author Jens Wilke
 */
public interface Semantic<K, V, R> {

  /**
   * Start of the operation. Either calls {@link Progress#wantData()} or
   * {@link Progress#wantMutation()}. A {@link Progress#wantMutation()}
   * at the start means we don't need the current data and will mutate the
   * entry unconditionally.
   */
  void start(K key, Progress<K, V, R> c);

  /**
   * Called with the entry containing the recent content. If this method finishes with
   * {@link Progress#wantMutation()} it will be called again after the entry is locked
   * for mutation to reevaluate the examination after concurrent operations on the
   * same entry have completed.
   */
  void examine(K key, Progress<K, V, R> c, ExaminationEntry<K, V> e);

  /**
   * Perform the mutation. The mutation is done by calling the methods on {@link Progress}.
   */
  void mutate(K key, Progress<K, V, R> c, ExaminationEntry<K, V> e);

  /**
   * Load is complete.
   */
  void loaded(K key, Progress<K, V, R> c, ExaminationEntry<K, V> e);

  /**
   * A write that does not depend on the current data, a put or remove. It does not wait
   * for a running load but neutralises it: the loaded value is not stored.
   */
  default boolean isBlindWrite() {
    return false;
  }

  /**
   * A write that does not read the current entry, so a stub is not restored for it, its address
   * goes back to the cold storage, which frees the content. Only asked when the operation
   * requested no data. The expiry policy sees no old entry then.
   */
  default boolean isWriteWithoutData() {
    return isBlindWrite();
  }

  /**
   * Base class to provide a default for the load result.
   */
  abstract class Base<K, V, R> implements Semantic<K, V, R> {

    /**
     * By default a load returns always the value as result. May be overridden to change.
     * This is only called when a load was requested.
     *
     * @param key
     * @param e the entry containing the old data
     */
    @SuppressWarnings("unchecked")
    @Override
    public void loaded(K key, Progress<K, V, R> c, ExaminationEntry<K, V> e) {
      c.result((R) e.getValueOrExceptionNoAccess());
    }

  }

  /**
   * Only update the entry. This does not need the entry to be present in the heap.
   */
  abstract class InsertOrUpdate<K, V, R> extends Base<K, V, R> {

    /** Instruct to lock the entry for the update. */
    @Override
    public final void start(K key, Progress<K, V, R> c) {
      c.wantMutation();
    }

    /**
     * Instruct to lock the entry for the update. Again, since examine may be called when
     * entry is there.
     */
    @Override
    public final void examine(K key, Progress<K, V, R> c, ExaminationEntry<K, V> e) {
      c.wantMutation();
    }

  }

  /**
   * Read a cache entry and do an optional mutation.
   */
  abstract class MightUpdate<K, V, R> extends Base<K, V, R> {

    /** Reqeust latest data */
    @Override
    public final void start(K key, Progress<K, V, R> c) {
      c.wantData();
    }

  }

  /**
   * Read a cache entry and do an mutation maybe based on the existing values.
   */
  abstract class Update<K, V, R> extends MightUpdate<K, V, R> {

    /** Unconditionally request mutation lock. */
    @Override
    public final void examine(K key, Progress<K, V, R> c, ExaminationEntry<K, V> e) { c.wantMutation(); }

  }

  /**
   * Read only operation.
   */
  abstract class Read<K, V, R> extends Base<K, V, R> {

    /** Instruct to provide the cache content */
    @Override
    public final void start(K key, Progress<K, V, R> c) {
      c.wantData();
    }

    /** No operation. */
    @Override
    public final void mutate(K key, Progress<K, V, R> c, ExaminationEntry<K, V> e) {
      assert false;
    }

  }

}
