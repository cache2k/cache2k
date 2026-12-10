// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.concurrency;

import java.util.concurrent.ThreadFactory;

/**
 * Provide the default implementation for the thread factory.
 *
 * @author Jens Wilke
 */
public class DefaultThreadFactoryProvider implements ThreadFactoryProvider {

  @Override
  public ThreadFactory newThreadFactory(String namePrefix) {
    return new GlobalThreadFactory(namePrefix);
  }

}
