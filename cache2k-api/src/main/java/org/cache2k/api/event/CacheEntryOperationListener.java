// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.event;

import org.cache2k.api.DataAware;

import java.util.EventListener;

/**
 * The root of all listeners that are called for an entry lifecycle and updates.
 *
 * @author Jens Wilke
 */
public interface CacheEntryOperationListener<K, V> extends EventListener, DataAware<K, V> {
}
