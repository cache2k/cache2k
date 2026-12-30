// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.io;

import org.cache2k.api.DataAwareCustomization;

/**
 * In read through mode exceptions are cached. Every time an entry is requested from the
 * cache a new exception is generated that wraps the original loader exception in a
 * {@link CacheLoaderException}. This behavior can be modified by registering a custom
 * exception propagator.
 *
 * <p>Exceptions should not be thrown directly but wrapped. Using this customization it
 * is possible to change the exception type or the message according to the information
 * available.
 *
 * <p>The propagator is only used when a value is accessed. It is not used when a cache
 * operation is triggered explicitly which might cause an exception, e.g.
 * {@link org.cache2k.api.Cache#loadAll(Iterable)}
 *
 * <p>Rationale: Although exceptions are propagated at many places, this happens for each exception
 * once. This class addresses the situation where a single exception is possibly rethrown
 * many times. More customization might be wanted, and, it would be very cumbersome
 * to wrap any value access of the cache API in a {@code try ... catch}.
 *
 * @author Jens Wilke
 * @since 2
 */
@FunctionalInterface
public interface ExceptionPropagator<K, V> extends DataAwareCustomization<K, V> {

  /**
   * Called when an entry value with exception is accessed.
   * Potentially wraps and rethrows the original exception.
   *
   * <p>The default implementation wraps the exception into a {@link CacheLoaderException}
   * and contains some id or timestamp of the original exception to show that we might
   * through multiple exceptions on each entry access for a single loader exception.
   *
   * <p>API rationale: We create an exception instead of doing a {@code throw} in the
   * exception propagator, to keep the control flow obvious in the calling method.
   *
   * @param loadExceptionInfo information of original exception and
   *                             when the original exception occurred.
   */
  RuntimeException propagateException(LoadExceptionInfo<K, V> loadExceptionInfo);

}
