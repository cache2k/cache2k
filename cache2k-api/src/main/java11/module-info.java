// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

/**
 * @author Jens Wilke
 */
module org.cache2k.api {
  requires transitive org.jspecify;
  exports org.cache2k;
  exports org.cache2k.config;
  exports org.cache2k.event;
  exports org.cache2k.expiry;
  exports org.cache2k.io;
  exports org.cache2k.processor;
  exports org.cache2k.spi;
  exports org.cache2k.operation;
  uses org.cache2k.spi.Cache2kCoreProvider;
}
