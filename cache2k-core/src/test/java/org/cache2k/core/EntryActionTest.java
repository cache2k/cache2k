// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.operation.ExaminationEntry;
import org.cache2k.core.operation.Progress;
import org.cache2k.core.operation.Semantic;
import org.cache2k.test.util.TestingBase;
import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * @author Jens Wilke
 */
public class EntryActionTest extends TestingBase {

  @Test
  public void testAbort() {
    BaseCache<Integer, Integer> bc = (BaseCache<Integer, Integer>) builder().build();
    Semantic op = new Semantic<Integer, Integer, Object>() {
      final AtomicInteger count = new AtomicInteger();

      @Override
      public void start(Integer key, Progress<Integer, Integer, Object> c) {
        c.wantData();
      }

      /**
       * Called twice to guarantee atomic behavior after locking
       * Call noMutation on second call to simulate a change in the entry that
       * would result in no mutation.
       */
      @Override
      public void examine(Integer key, Progress<Integer, Integer, Object> c,
                          ExaminationEntry<Integer, Integer> e) {
        if (count.getAndIncrement() % 2 == 0) {
          c.wantMutation();
        } else {
          c.noMutation();
        }
      }

      @Override
      public void mutate(Integer key, Progress<Integer, Integer, Object> c,
                         ExaminationEntry<Integer, Integer> e) {
        c.put(123);
      }

      @Override
      public void loaded(Integer key, Progress<Integer, Integer, Object> c,
                         ExaminationEntry<Integer, Integer> e) {

      }
    };
    bc.execute(1, op);
    assertThat(bc.containsKey(1)).isFalse();
    assertThat(bc.asMap().size() == 0).isTrue();
    bc.put(1, 987);
    bc.execute(1, op);
    assertThat((int) bc.peek(1))
      .as("unchanged")
      .isEqualTo(987);
  }

}
