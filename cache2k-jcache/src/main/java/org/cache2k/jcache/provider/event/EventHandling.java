// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.event;

import org.cache2k.api.config.Cache2kConfig;

import javax.cache.configuration.CacheEntryListenerConfiguration;
import java.util.Collection;
import java.util.Collections;

/**
 * Handles registering event listeners and event dispatching according to the JCache spec.
 * See Impl.
 *
 * @author Jens Wilke
 */
public interface EventHandling<K, V> {

  EventHandling DISABLED = new EventHandling() {
    private static final String ERROR =
      "Registering a listener on an active cache not enabled, " +
      "enable with: supportOnlineListenerAttachment";

    @Override
    public boolean deregisterListener(CacheEntryListenerConfiguration cfg) {
      throw new UnsupportedOperationException(ERROR);
    }

    @Override
    public Collection<CacheEntryListenerConfiguration> getAllListenerConfigurations() {
      return Collections.emptyList();
    }

    @Override
    public void registerListener(CacheEntryListenerConfiguration cfg) {
      throw new UnsupportedOperationException(ERROR);
    }

    @Override
    public void addInternalListenersToCache2kConfiguration(Cache2kConfig cfg) {

    }
  };

  void registerListener(CacheEntryListenerConfiguration<K, V> cfg);

  // keep it for now
  @SuppressWarnings("UnusedReturnValue")
  boolean deregisterListener(CacheEntryListenerConfiguration<K, V> cfg);

  Collection<CacheEntryListenerConfiguration<K, V>> getAllListenerConfigurations();

  void addInternalListenersToCache2kConfiguration(Cache2kConfig<K, V> cfg);

}
