// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

import org.cache2k.core.spi.CacheConfigProvider;
import org.cache2k.extra.config.provider.CacheConfigProviderImpl;

/**
 * @author Jens Wilke
 */
module org.cache2k.api.config {
  requires java.xml;
  requires org.cache2k.api;
  requires org.cache2k.core;
  provides CacheConfigProvider with CacheConfigProviderImpl;

}
