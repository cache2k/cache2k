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
public class IdleScanPlaybackIT {

  @Test
  public void testUnbounded46() {
    int[] trace = Trace.WEBLOG424_NOROBOTS.get();
    TimeTracePlaybackTest.PlaybackResult res =
      TimeTracePlaybackTest.runWithCache2k(Long.MAX_VALUE, 46 * 60, trace);
    // previous values with scan pauses and 29 mins:
    // assertEquals(47671, res.hitCount);
    // assertEquals(3851, res.maxSize);
    // assertEquals(1398, res.getAverageSize());
    // before the fix of #206, which evicted hot entries with hits:
    // assertEquals(47108, res.hitCount);
    // assertEquals(3483, res.maxSize);
    // assertEquals(1373, res.getAverageSize());
    // before the scan accounting fix, which scanned slower than configured:
    // assertEquals(47121, res.hitCount);
    // assertEquals(3479, res.maxSize);
    // assertEquals(1374, res.getAverageSize());
    // scan rounds paced by count, before the idle stamp:
    // assertEquals(47028, res.hitCount);
    // assertEquals(3455, res.maxSize);
    // assertEquals(1364, res.getAverageSize());
    // with the idle stamp entries stay at least one scan time, more hits at the same average
    // size, see TimeTracePlaybackTest.idleScanBeatsTimeToIdleAtSameSize
    // with the insert stamped exactly from the clock:
    // assertEquals(47456, res.hitCount);
    // assertEquals(3674, res.maxSize);
    // assertEquals(1409, res.getAverageSize());
    // the idle scan passes the stamp at each wakeup, an insert rounds it up by one step
    assertEquals(47627, res.hitCount);
    assertEquals(3753, res.maxSize);
    assertEquals(1442, res.getAverageSize());
  }

  @Test
  public void testCap1000() {
    int[] trace = Trace.WEBLOG424_NOROBOTS.get();
    TimeTracePlaybackTest.PlaybackResult res =
      TimeTracePlaybackTest.runWithCache2k(1000, 46 * 60, trace);
    // before the fix of #206: 46899, before the scan accounting fix: 46934, 954,
    // before the idle stamp: 46908, 953, insert stamped exactly from the clock: 46943, 955
    assertEquals(46954, res.hitCount);
    assertEquals(1000, res.maxSize);
    assertEquals(956, res.getAverageSize());
  }

}
