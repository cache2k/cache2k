// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

/**
 * @author Jens Wilke
 */
module org.cache2k.api {
  requires transitive org.jspecify;
  exports org.cache2k.api;
  exports org.cache2k.api.config;
  exports org.cache2k.api.event;
  exports org.cache2k.api.expiry;
  exports org.cache2k.api.io;
  exports org.cache2k.api.processor;
  exports org.cache2k.api.spi;
  exports org.cache2k.api.operation;
  uses org.cache2k.api.spi.Cache2kCoreProvider;
}
