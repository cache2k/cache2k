// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.event;

import javax.cache.Cache;
import javax.cache.event.EventType;

/**
 * Entry event with original value for update events.
 *
 * @author Jens Wilke
 */
public class EntryEventWithOldValue<K, V> extends EntryEvent<K, V> {

  private final V oldValue;

  public EntryEventWithOldValue(Cache source, EventType eventType, K key, V value, V oldValue) {
    super(source, eventType, key, value);
    this.oldValue = oldValue;
  }

  @Override
  public V getOldValue() {
    return oldValue;
  }

  @Override
  public boolean isOldValueAvailable() {
    return true;
  }

}
