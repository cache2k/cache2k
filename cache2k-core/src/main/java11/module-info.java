// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

import org.cache2k.core.spi.CacheConfigProvider;

/**
 * @author Jens Wilke
 */
module org.cache2k.core {
  requires org.cache2k.api;
  requires static java.logging;
  requires static org.slf4j;
  exports org.cache2k.core.internal;
  exports org.cache2k.core.spi;
  exports org.cache2k.core.log;
  exports org.cache2k.core.common;
  uses org.cache2k.core.log.LogFactory;
  uses CacheConfigProvider;
  uses org.cache2k.core.spi.CacheLifeCycleListener;
  uses org.cache2k.core.spi.CacheManagerLifeCycleListener;
  uses org.cache2k.core.CacheImplementationProvider;
  provides org.cache2k.api.spi.Cache2kCoreProvider with org.cache2k.core.Cache2kCoreProviderImpl;
}
