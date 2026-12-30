// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.support;

import org.cache2k.api.Cache;

/**
 * Decorated cache interface for testing.
 *
 * @author Jens Wilke
 */
public interface ExtendedCache<K, V> extends Cache<K, V> {
}
