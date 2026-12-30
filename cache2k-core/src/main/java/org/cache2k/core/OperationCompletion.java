// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.io.CacheLoaderException;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;

/**
 * Completes when each operation for a key completes and propagates exception.
 * At the moment the keys are not used and just a simple count is done. Later we
 * may do additional bookkeeping and fault detection based on the keys.
 *
 * @author Jens Wilke
 */
public class OperationCompletion<K> {

  private final CompletableFuture<Void> future = new CompletableFuture<>();
  private final int initialCount;
  private volatile int countDown;
  private volatile int exceptionCount;
  private volatile Throwable exception;

  public OperationCompletion(Set<K> keys) {
    initialCount = countDown = keys.size();
  }

  /**
   * Notify that operation for one key has been completed. Calls listeners when
   * all keys of the bulk operation have been processed.
   *
   * @param key key which operation completed. The key is not used internally at the
   *            moment. May be used at a later time for debugging or error reporting
   *            purposes.
   * @param exception exception if completed exceptionally, or null on success
   */
  public void complete(K key, Throwable exception) {
    if (exception != null) {
      BULK_OP_EXCEPTION_COUNT.incrementAndGet(this);
      BULK_OP_EXCEPTION.compareAndSet(this, null, exception);
    }
    int i = BULK_OP_COUNT.decrementAndGet(this);
    assert i >= 0;
    if (i == 0) { allCompleted(); }
  }

  public CompletableFuture<Void> getFuture() {
    return future;
  }

  private void allCompleted() {
    if (exceptionCount == 0) {
      future.complete(null);
      return;
    }
    CacheLoaderException bulkLoaderException =
      BulkResultCollector.createBulkLoaderException(exceptionCount, initialCount, exception);
    future.completeExceptionally(bulkLoaderException);
  }

  static final AtomicIntegerFieldUpdater<OperationCompletion> BULK_OP_COUNT =
    AtomicIntegerFieldUpdater.newUpdater(OperationCompletion.class, "countDown");

  static final AtomicIntegerFieldUpdater<OperationCompletion> BULK_OP_EXCEPTION_COUNT =
    AtomicIntegerFieldUpdater.newUpdater(OperationCompletion.class, "exceptionCount");

  static final AtomicReferenceFieldUpdater<OperationCompletion, Throwable> BULK_OP_EXCEPTION =
    AtomicReferenceFieldUpdater.newUpdater(OperationCompletion.class, Throwable.class,
      "exception");

}
