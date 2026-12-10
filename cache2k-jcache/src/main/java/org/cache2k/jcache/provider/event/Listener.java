// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.event;

import javax.cache.configuration.CacheEntryListenerConfiguration;
import javax.cache.event.CacheEntryCreatedListener;
import javax.cache.event.CacheEntryEventFilter;
import javax.cache.event.CacheEntryExpiredListener;
import javax.cache.event.CacheEntryListener;
import javax.cache.event.CacheEntryRemovedListener;
import javax.cache.event.CacheEntryUpdatedListener;
import javax.cache.event.EventType;

/**
 * Holds the configuration, the filter and the JSR107 listener itself.
 *
 * @author Jens Wilke
 */
abstract class Listener<K, V> {

  CacheEntryListenerConfiguration<K, V> config;
  CacheEntryEventFilter<K, V> filter;
  CacheEntryListener<K, V> entryListener;

  Listener(CacheEntryListenerConfiguration<K, V> config,
           CacheEntryEventFilter<K, V> filter, CacheEntryListener<K, V> entryListener) {
    this.config = config;
    this.filter = filter;
    this.entryListener = entryListener;
  }

  public abstract EventType getEventType();

  public abstract void fire(EntryEvent<K, V> e);

  static class Created<K, V> extends Listener<K, V> {

    CacheEntryCreatedListener<K, V> listener;

    Created(CacheEntryListenerConfiguration<K, V> config, CacheEntryEventFilter<K, V> filter,
            CacheEntryCreatedListener<K, V> listener) {
      super(config, filter, listener);
      this.listener = listener;
    }

    @Override
    public EventType getEventType() {
      return EventType.CREATED;
    }

    public void fire(EntryEvent<K, V> e) {
      if (filter != null && !filter.evaluate(e)) {
        return;
      }
      listener.onCreated(e);
    }

  }

  static class Updated<K, V> extends Listener<K, V> {

    CacheEntryUpdatedListener<K, V> listener;

    Updated(CacheEntryListenerConfiguration<K, V> config, CacheEntryEventFilter<K, V> filter,
            CacheEntryUpdatedListener<K, V> listener) {
      super(config, filter, listener);
      this.listener = listener;
    }

    @Override
    public EventType getEventType() {
      return EventType.UPDATED;
    }

    public void fire(EntryEvent<K, V> e) {
      if (filter != null && !filter.evaluate(e)) {
        return;
      }
      listener.onUpdated(e);
    }

  }

  static class Removed<K, V> extends Listener<K, V> {

    CacheEntryRemovedListener<K, V> listener;

    Removed(CacheEntryListenerConfiguration<K, V> config, CacheEntryEventFilter<K, V> filter,
            CacheEntryRemovedListener<K, V> listener) {
      super(config, filter, listener);
      this.listener = listener;
    }

    @Override
    public EventType getEventType() {
      return EventType.REMOVED;
    }

    public void fire(EntryEvent<K, V> e) {
      if (filter != null && !filter.evaluate(e)) {
        return;
      }
      listener.onRemoved(e);
    }

  }

  static class Expired<K, V> extends Listener<K, V> {

    CacheEntryExpiredListener<K, V> listener;

    Expired(CacheEntryListenerConfiguration<K, V> config, CacheEntryEventFilter<K, V> filter,
            CacheEntryExpiredListener<K, V> listener) {
      super(config, filter, listener);
      this.listener = listener;
    }

    @Override
    public EventType getEventType() {
      return EventType.EXPIRED;
    }

    public void fire(EntryEvent<K, V> e) {
      if (filter != null && !filter.evaluate(e)) {
        return;
      }
      listener.onExpired(e);
    }

  }

}
