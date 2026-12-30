// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api;

/**
 * Parent for all interfaces dealing with cached data. This is used to establish a common
 * contract for the K and V type parameter.
 *
 * @author Jens Wilke
 * @param <K> non-null type for the cache key
 * @param <V> non-null type for the cache value. cache2k does not store {@code null} values.
 * @since 2.0
 */
public interface DataAware<K, V> { }
