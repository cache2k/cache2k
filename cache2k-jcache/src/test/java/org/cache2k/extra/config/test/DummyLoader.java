// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.api.io.CacheLoader;

/**
 * Just for testing the XML configuration
 *
 * @author Jens Wilke
 */
public class DummyLoader implements CacheLoader {

  @Override
  public Object load(Object key) throws Exception {
    return null;
  }

}
