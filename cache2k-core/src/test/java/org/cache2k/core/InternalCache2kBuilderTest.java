// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.cache2k.api.config.Cache2kConfig.UNSET_LONG;
import static org.cache2k.core.eviction.EvictionFactory.determineSegmentCount;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class InternalCache2kBuilderTest {

  @Test
  public void determineSegmentCount_strictEviction() {
    int segs = determineSegmentCount(
      true, 12, true, 1000000,
      UNSET_LONG, 32);
    assertThat(segs).isEqualTo(1);
  }

  @Test
  public void determineSegmentCount_regularConcurrency() {
    int segs = determineSegmentCount(
      false, 12, false, 1000000,
      UNSET_LONG, 0);
    assertThat(segs).isEqualTo(2);
  }

  @Test
  public void determineSegmentCount_singleProcessor() {
    int segs = determineSegmentCount(
      false, 1, true, 1000000,
      UNSET_LONG, 0);
    assertThat(segs).isEqualTo(1);
  }

  @Test
  public void determineSegmentCount_boostConcurrency() {
    int segs = determineSegmentCount(
      false, 12, true,
      1000000, UNSET_LONG, 0);
    assertThat(segs).isEqualTo(16);
  }

  @Test
  public void determineSegmentCount_noSegmentationBelow1000Entries() {
    int segs = determineSegmentCount(
      false, 12,  true,
      999, UNSET_LONG, 0);
    assertThat(segs).isEqualTo(1);
  }

  @Test
  public void determineSegmentCount_override12() {
    int segs = determineSegmentCount(
      false, 12, true,
      1000000, UNSET_LONG, 12);
    assertThat(segs).isEqualTo(16);
  }

  @Test
  public void determineSegmentCount_override1() {
    int segs = determineSegmentCount(
      false, 12, true,
      1000000, UNSET_LONG, 1);
    assertThat(segs).isEqualTo(1);
  }

  @Test
  public void determineSegmentCount_override16() {
    int segs = determineSegmentCount(
      false, 12, true,
      1000000, UNSET_LONG, 16);
    assertThat(segs).isEqualTo(16);
  }

  @Test
  public void determineSegmentCount_override17() {
    int segs = determineSegmentCount(
      false, 12, true, 1000000,
      UNSET_LONG, 17);
    assertThat(segs).isEqualTo(32);
  }

  @Test
  public void determineSegmentCount_override32() {
    int segs = determineSegmentCount(
      false, 12, true, 1000000,
      UNSET_LONG, 32);
    assertThat(segs).isEqualTo(32);
  }

  /**
   * Time reference and executor of the build context are available only after the
   * build has set them.
   */
  @Test
  public void timeReferenceAndExecutorNotSetYet() {
    InternalCache2kBuilder<Object, Object> b =
      new InternalCache2kBuilder<>(new Cache2kConfig<>(), null);
    assertThatThrownBy(b::getTimeReference).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(b::getExecutor).isInstanceOf(IllegalStateException.class);
  }

}
