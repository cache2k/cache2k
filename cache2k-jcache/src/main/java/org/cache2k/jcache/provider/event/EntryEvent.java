// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.event;

import javax.cache.Cache;
import javax.cache.event.CacheEntryEvent;
import javax.cache.event.EventType;
import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Entry events without original value, for created, expired and removed events.
 *
 * @author Jens Wilke
 */
public class EntryEvent<K, V> extends CacheEntryEvent<K, V>
  implements Iterable<CacheEntryEvent<? extends K, ? extends V>> {

  private final K key;
  private final V value;

  public EntryEvent(Cache source, EventType eventType, K key, V value) {
    super(source, eventType);
    this.key = key;
    this.value = value;
  }

  @Override
  public V getOldValue() {
    return null;
  }

  @Override
  public boolean isOldValueAvailable() {
    return false;
  }

  @Override
  public K getKey() {
    return key;
  }

  @Override
  public V getValue() {
    return value;
  }

  @Override
  public <T> T unwrap(Class<T> clazz) {
    return null;
  }

  @Override
  public Iterator<CacheEntryEvent<? extends K, ? extends V>> iterator() {
    return new Iterator<CacheEntryEvent<? extends K, ? extends V>>() {
      boolean hasNext = true;

      @Override
      public boolean hasNext() {
        return hasNext;
      }

      @Override
      public CacheEntryEvent<? extends K, ? extends V> next() {
        if (hasNext) {
          hasNext = false;
          return EntryEvent.this;
        }
        throw new NoSuchElementException();
      }

      @Override
      public void remove() {
        throw new UnsupportedOperationException();
      }
    };
  }

}
