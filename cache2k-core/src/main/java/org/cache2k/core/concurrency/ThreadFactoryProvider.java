// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.concurrency;

import java.util.concurrent.ThreadFactory;

/**
 * Provider interface for a thread factory. This makes it possible to change
 * the thread factory via the {@link org.cache2k.core.internal.InternalConfig}.
 *
 * @author Jens Wilke
 */
public interface ThreadFactoryProvider {

  ThreadFactoryProvider DEFAULT = new DefaultThreadFactoryProvider();
  
  /**
   * Construct a new thread factory for the pool.
   */
  ThreadFactory newThreadFactory(String namePrefix);

}
