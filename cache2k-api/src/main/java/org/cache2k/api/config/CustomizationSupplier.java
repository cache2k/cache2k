// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

import org.jspecify.annotations.NonNull;

/**
 * Supplies cache customizations like {@code ExpiryPolicy} or {@code CacheLoader}.
 * An implementation must implement proper a {@code hashCode} and {@code equals} method.
 *
 * <p>Implementations of this class need to be bean compatible and should only define
 * supported property types. This is needed if this supplier is used within
 * a default configuration do a deep copy. If suppliers do not support this
 * they must not have a default constructor, such as {@link CustomizationReferenceSupplier}.
 *
 * @param <T> the type for the customization. Typically, extends
 *           {@link org.cache2k.api.Customization}, but can be
 *           {@link java.util.concurrent.Executor} as well
 * @author Jens Wilke
 */
@FunctionalInterface
public interface CustomizationSupplier<@NonNull T> {

  /**
   * Create or return an existing customization instance.
   *
   * @return created customization, never {@code null}
   */
  T supply(CacheBuildContext<?, ?> buildContext);

}
