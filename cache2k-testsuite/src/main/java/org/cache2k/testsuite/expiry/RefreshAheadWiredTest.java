// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.expiry;

import org.cache2k.api.Cache2kBuilder;

/**
 * @author Jens Wilke
 */
public class RefreshAheadWiredTest<K, V> extends RefreshAheadTest<K, V> {

  @Override
  protected Cache2kBuilder<K, V> provideBuilder() {
    return super.provideBuilder().setup(this::enableWiredCache);
  }

}
