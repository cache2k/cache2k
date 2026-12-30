// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.jspecify.annotations.Nullable;
import org.cache2k.api.processor.EntryProcessingException;
import org.cache2k.api.processor.EntryProcessingResult;

/**
 * @author Jens Wilke
 */
@SuppressWarnings("Convert2Diamond")
public class EntryProcessingResultFactory {

  private EntryProcessingResultFactory() { }

  public static <R> EntryProcessingResult<R> result(R result) {
    return new EntryProcessingResult<R>() {
      @Override
      public @Nullable R getResult() {
        return result;
      }

      @Override
      public @Nullable Throwable getException() {
        return null;
      }
    };
  }

  public static <R> EntryProcessingResult<R> exception(Throwable exception) {
    if (exception instanceof EntryProcessingException) {
      exception = exception.getCause();
    }
    Throwable finalException = exception;
    return new EntryProcessingResult<R>() {
      @Override
      public @Nullable R getResult() {
        throw new EntryProcessingException(finalException);
      }

      @Override
      public @Nullable Throwable getException() {
        return finalException;
      }
    };
  }

}
