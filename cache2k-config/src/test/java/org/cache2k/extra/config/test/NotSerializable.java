// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CustomizationSupplier;

/**
 * @author Jens Wilke
 */
public class NotSerializable implements CustomizationSupplier {

  private int xy;

  @Override
  public Object supply(CacheBuildContext context) {
    return null;
  }

}
