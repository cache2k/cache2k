// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

/**
 * Main package for cache2k API containing functions to build and access a cache.
 *
 * <p>A {@link org.cache2k.api.Cache} can be created the {@link org.cache2k.api.Cache2kBuilder}. Besides,
 * the parameters that can be set via the builder, a cache can be further customized and extended
 * via a {@link org.cache2k.api.io.CacheLoader}, {@link org.cache2k.api.io.CacheWriter},
 * {@link org.cache2k.api.expiry.ExpiryPolicy} or {@link org.cache2k.api.io.ResiliencePolicy}.
 *
 * @author Jens Wilke
 * @see <a href="https://cache2k.org>cache2k homepage</a>
 * @see <a href="https://cache2k.org/docs/latest/user-guide.html">cache2k User Guide</a>
 */
@NullMarked
package org.cache2k.api;

import org.jspecify.annotations.NullMarked;
