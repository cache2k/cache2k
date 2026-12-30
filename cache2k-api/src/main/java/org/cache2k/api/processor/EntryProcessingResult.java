// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.processor;

import org.jspecify.annotations.Nullable;

/**
 * Result tuple for {@code Cache.invokeAll()}.
 *
 * @see EntryProcessor
 * @see org.cache2k.api.Cache#invokeAll
 * @author Jens Wilke
 */
public interface EntryProcessingResult<@Nullable R> {

  /**
   * Result of entry processing.
   *
   * @throws EntryProcessingException if an exception occurred during processing.
   */
  @Nullable R getResult();

  /**
   * Original exception from entry processing or {@code null} if no exception occurred.
   * If this is {@code null}, {@link #getResult} will not throw an exception.
   */
  @Nullable Throwable getException();

}
