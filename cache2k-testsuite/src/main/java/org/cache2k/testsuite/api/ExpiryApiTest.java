// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.api;

import static org.cache2k.api.expiry.Expiry.*;
import static org.junit.jupiter.api.Assertions.*;

import org.cache2k.api.expiry.Expiry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Test functionality in API package.
 *
 * @author Jens Wilke
 */
@Tag("org.cache2k.testing.category.FastTests")
public class ExpiryApiTest {

  @Test
  public void toSharp_PassEternal() {
    assertEquals(ETERNAL, toSharpTime(ETERNAL)) ;
  }

  @Test
  public void toSharp_passNegative() {
    assertEquals(-123, toSharpTime(-123));
  }

  @Test
  public void toSharp_positive() {
    assertEquals(-123, toSharpTime(123));
  }

  @Test
  public void mix_preferRefreshIfPitIsEternal() {
    assertEquals(105, mixTimeSpanAndPointInTime(100, 5, ETERNAL));
  }

  @Test
  public void mix_preferRefreshIfPitFar() {
    assertEquals(105, mixTimeSpanAndPointInTime(100, 5, 200));
  }

  @Test
  public void mix_preferPitIfCloser() {
    assertEquals(104, mixTimeSpanAndPointInTime(100, 5, 104));
  }

  @Test
  public void mix_preferPitEqual() {
    assertEquals(105, mixTimeSpanAndPointInTime(100, 5, 105));
  }

  @Test
  public void mix_preferPitEqual_sharp() {
    assertEquals(-105, mixTimeSpanAndPointInTime(100, 5, -105));
  }

  @Test
  public void mix_preferPitIfCloser_Max() {
    assertEquals(104, mixTimeSpanAndPointInTime(100, Long.MAX_VALUE, 104));
  }

  @Test
  public void mix_shorterTimeSpanIfPitIsNear() {
    assertEquals(101, mixTimeSpanAndPointInTime(100, 5, -106));
  }

  @Test
  public void mix_noSharp_passIfPitIsNear() {
    assertEquals(105, mixTimeSpanAndPointInTime(100, 5, 106));
  }

  @Test
  public void testEarliestTime() {
    assertEquals(123, Expiry.earliestTime(100, 123, 150));
    assertEquals(123, Expiry.earliestTime(100, 150, 123));
    assertEquals(123, Expiry.earliestTime(100, 123, 88));
    assertEquals(123, Expiry.earliestTime(100, 88, 123));

    assertEquals(123, Expiry.earliestTime(100, 123, 150));
    assertEquals(123, Expiry.earliestTime(100, 150, 123));
    assertEquals(123, Expiry.earliestTime(100, 123, 0));
    assertEquals(123, Expiry.earliestTime(100, 0, 123));

    assertEquals(123, Expiry.earliestTime(123, 123, 150));
    assertEquals(123, Expiry.earliestTime(123, 150, 123));
    assertEquals(123, Expiry.earliestTime(123, 123, 88));
    assertEquals(123, Expiry.earliestTime(123, 88, 123));

    assertEquals(Long.MAX_VALUE, Expiry.earliestTime(100, 0, 0));
    assertEquals(Long.MAX_VALUE, Expiry.earliestTime(100, 88, 88));
  }

}
