// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.processor;

import org.cache2k.api.DataAware;
import org.jspecify.annotations.Nullable;

/**
 * An invokable function to perform an atomic operation on a cache entry. The entry
 * processor is called via {@link org.cache2k.api.Cache#invoke} or
 * {@link org.cache2k.api.Cache#invokeAll}.
 *
 * <p>With the entry processor it is possible to realize arbitrary operation
 * semantics for an entry. For example, the method {@link org.cache2k.api.Cache#replaceIfEquals}
 * can be expressed with the entry processor as follows:
 *
 *  <pre> {@code
 *
 *    public boolean replaceIfEquals(final K key, final V oldValue, final V newValue) {
 *      EntryProcessor<K, V, Boolean> p = new EntryProcessor<K, V, Boolean>() {
 *        public Boolean process(MutableCacheEntry<K, V> entry) {
 *          if (!entry.exists()) {
 *            return false;
 *          }
 *          if (oldValue == null) {
 *            if (null != entry.getValue()) {
 *              return false;
 *            }
 *          } else {
 *            if (!oldValue.equals(entry.getValue())) {
 *              return false;
 *            }
 *          }
 *          entry.setValue(newValue);
 *          return true;
 *        }
 *      };
 *      return cache.invoke(key, p);
 *    }
 * }</pre>
 *
 * <p>For effects on the loader and writer and further details consult the documentation
 * on the {@link MutableCacheEntry}
 *
 * @author Jens Wilke
 * @see MutableCacheEntry
 * @see org.cache2k.api.Cache#invoke
 * @see org.cache2k.api.Cache#invokeAll
 */
@FunctionalInterface
public interface EntryProcessor<K, V, @Nullable R> extends DataAware<K, V> {

  /**
   * Examines or mutates an entry.
   *
   * <p><b>Important:</b> The method must not have any side effects except on the processed entry.
   * For one call to {@link org.cache2k.api.Cache#invoke} the method might be called several times.
   * Some methods of {@link MutableCacheEntry} throw exceptions that are consumed by the
   * cache to do asynchronous processing.
   *
   * <p>The cache is only modified, if the method completes without exception.
   *
   * @param entry the entry to examine or mutate. The reference is only valid within a method call
   * @return a user defined result, that will be passed through and returned
   * @throws Exception an arbitrary exception that will be wrapped into a
   *         {@link EntryProcessingException}.
   *         If an exception happens, the cache content will not be altered.
   */
  @Nullable R process(MutableCacheEntry<K, V> entry) throws Exception;

}
