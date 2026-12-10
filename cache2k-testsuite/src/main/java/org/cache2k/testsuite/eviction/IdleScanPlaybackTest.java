// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.eviction;

import org.cache2k.testing.category.SlowTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.junit.Assert.assertEquals;

/**
 * Playback test for idle scanner. Check that results are stable.
 *
 * @author Jens Wilke
 */
@Category(SlowTests.class)
public class IdleScanPlaybackTest {

  @Test
  public void testUnbounded46() {
    int[] trace = Trace.WEBLOG424_NOROBOTS.get();
    TimeTracePlaybackTest.PlaybackResult res =
      TimeTracePlaybackTest.runWithCache2k(Long.MAX_VALUE, 46 * 60, trace);
    // previous values with scan pauses and 29 mins:
    // assertEquals(47671, res.hitCount);
    // assertEquals(3851, res.maxSize);
    // assertEquals(1398, res.getAverageSize());
    assertEquals(47108, res.hitCount);
    assertEquals(3483, res.maxSize);
    assertEquals(1373, res.getAverageSize());
  }

  @Test
  public void testCap1000() {
    int[] trace = Trace.WEBLOG424_NOROBOTS.get();
    TimeTracePlaybackTest.PlaybackResult res =
      TimeTracePlaybackTest.runWithCache2k(1000, 46 * 60, trace);
    assertEquals(46899, res.hitCount);
    assertEquals(1000, res.maxSize);
    assertEquals(954, res.getAverageSize());
  }

}
