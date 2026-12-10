// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.util;

/**
 * @author Jens Wilke
 */
public class IntCountingCacheSource extends CacheSourceForTesting<Integer,Integer> {

  @Override
  public Integer load(Integer o) {
    incrementLoadCalledCount();
    return o;
  }
}
