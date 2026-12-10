// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.Cache;
import org.cache2k.processor.EntryProcessor;
import org.cache2k.processor.MutableCacheEntry;
import org.cache2k.test.util.IntCacheRule;
import org.cache2k.testing.category.SlowTests;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static java.lang.System.currentTimeMillis;
import static java.lang.Thread.sleep;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for the entry processor, timing related.
 *
 * @author Jens Wilke
 * @see EntryProcessor
 * @see Cache#invoke(Object, EntryProcessor)
 * @see Cache#invokeAll(Iterable, EntryProcessor)
 */
@Category(SlowTests.class)
public class SlowEntryProcessorTest {

  static final Integer KEY = 3;

  /** Provide unique standard cache per method */
  @Rule public IntCacheRule target = new IntCacheRule();

  /**
   * Modification timestamp should be set to the time just before the processor
   * was invoked. Needs some reorganization in the time handling of entry action.
   */
  @Test @Ignore("TODO: SlowEntryProcessorTest.modificationTime_reference_before_invoke")
  public void modificationTime_reference_before_invoke() {
    Cache<Integer, Integer> c = target.cache();
    long t0 = currentTimeMillis();
    c.invoke(KEY, e -> {
      e.setValue((int) (currentTimeMillis() - t0));
      sleep(1);
      return null;
    });
    assertThat((Long) c.invoke(KEY, MutableCacheEntry::getModificationTime))
      .isLessThanOrEqualTo((t0 + c.peek(KEY)));
  }

}
