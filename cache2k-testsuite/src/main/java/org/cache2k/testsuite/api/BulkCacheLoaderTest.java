// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.api;

import org.assertj.core.api.Assertions;
import org.cache2k.api.io.AsyncBulkCacheLoader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class BulkCacheLoaderTest {

  @Test
  public void test() {
    List<Object> keys = new ArrayList<>();
    AtomicReference<Throwable> reference = new AtomicReference<>();
    AsyncBulkCacheLoader.BulkCallback<Integer, Integer> cb =
      new AsyncBulkCacheLoader.BulkCallback() {
        @Override
        public void onLoadSuccess(Map data) { }

        @Override
        public void onLoadSuccess(Object key, Object value) { }

        @Override
        public void onLoadFailure(Throwable exception) { }

        @Override
        public void onLoadFailure(Object key, Throwable exception) {
          keys.add(key);
          reference.set(exception);
        }
      };
    cb.onLoadFailure(Arrays.asList(1, 2 ,3), new RuntimeException());
    assertThat(keys).containsExactlyInAnyOrder(1, 2, 3);
    assertThat(reference.get()).isNotNull();
  }

}
