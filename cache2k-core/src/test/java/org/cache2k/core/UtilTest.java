// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.assertj.core.api.Assertions;
import org.cache2k.api.CacheException;
import org.cache2k.core.util.Util;
import org.cache2k.pinpoint.ExpectedException;
import org.junit.Test;

import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @author Jens Wilke
 */
public class UtilTest {

  @Test
  public void waitFor() {
    CompletableFuture<Void> uncompleted = new CompletableFuture<>();
    Thread.currentThread().interrupt();
    Util.waitFor(uncompleted);
    assertThat(Thread.interrupted());
    CompletableFuture<Void> completeExceptional = new CompletableFuture<>();
    completeExceptional.completeExceptionally(new ExpectedException());
    assertThatCode(() -> Util.waitFor(completeExceptional))
      .isInstanceOf(CacheException.class)
      .getRootCause().isInstanceOf(ExpectedException.class);
    CompletableFuture<Void> completed = new CompletableFuture<>();
    completed.complete(null);
    Util.waitFor(completed);
  }
}
