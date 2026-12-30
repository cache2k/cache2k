// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.api;

import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.ToggleFeature;

public class DummyToggleFeature extends ToggleFeature {

  @Override
  protected <K, V> void doEnlist(CacheBuildContext<K, V> ctx) {
  }

}
