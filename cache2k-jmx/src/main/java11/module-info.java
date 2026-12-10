// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

/**
 * @author Jens Wilke
 */
module org.cache2k.jmx {
  exports org.cache2k.extra.jmx;
  requires java.management;
  requires org.cache2k.api;
  requires org.cache2k.core;
}
