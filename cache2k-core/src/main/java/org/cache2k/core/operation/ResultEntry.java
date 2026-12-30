// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.operation;

import org.cache2k.api.CacheEntry;

/**
 * Needed for getAll and peekAll to have the valueOrException.
 *
 * @author Jens Wilke
 */
public interface ResultEntry<K, V> extends CacheEntry<K, V>, ExaminationEntry<K, V> {
}
