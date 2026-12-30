// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The access wrapper counts the reads of a value for the refresh ahead policy.
 *
 * @see AccessWrapper
 */
@Category(FastTests.class)
@SuppressWarnings({"rawtypes", "unchecked", "SynchronizationOnLocalVariableOrMethodParameter"})
public class AccessWrapperTest {

  /**
   * A plain value has no access count, it counts as accessed and is refreshed.
   */
  @Test
  public void plainValue() {
    assertThat(AccessWrapper.wasAccessed("value")).isTrue();
    assertThat(AccessWrapper.shouldRefresh("value")).isTrue();
  }

  /**
   * After the minimum access count is reached the wrapper replaces itself with the value.
   */
  @Test
  public void resetAfterAccessCount() {
    Entry<Integer, String> e = new ObjKeyEntry<>();
    Object wrapper = AccessWrapper.of(e, "value", 1);
    synchronized (e) {
      e.setValueAndRawExpiry(wrapper, ExpiryTimeValues.ETERNAL);
    }
    assertThat(AccessWrapper.wasAccessed(wrapper)).isFalse();
    assertThat(AccessWrapper.shouldRefresh(wrapper)).isFalse();
    assertThat(e.getValueOrExceptionNoAccess()).isEqualTo("value");
    assertThat(e.toString()).contains("valueId=" + System.identityHashCode("value"));
    assertThat(AccessWrapper.wasAccessed(wrapper)).as("no access counted").isFalse();
    assertThat(((AccessWrapper<String>) wrapper).getValue()).isEqualTo("value");
    assertThat(AccessWrapper.wasAccessed(wrapper)).isTrue();
    assertThat(e.getValueOrWrapper()).isSameAs(wrapper);
    assertThat(((AccessWrapper<String>) wrapper).getValue()).isEqualTo("value");
    assertThat(e.getValueOrWrapper()).as("count reached, reset to value").isEqualTo("value");
  }

  /**
   * The wrapper does not reset an entry that was updated meanwhile.
   */
  @Test
  public void noResetAfterUpdate() {
    Entry<Integer, String> e = new ObjKeyEntry<>();
    AccessWrapper<String> wrapper = (AccessWrapper<String>) AccessWrapper.of(e, "value", 0);
    synchronized (e) {
      e.setValueAndRawExpiry("other", ExpiryTimeValues.ETERNAL);
    }
    assertThat(wrapper.getValue()).isEqualTo("value");
    assertThat(e.getValueOrWrapper()).isEqualTo("other");
  }

  /**
   * An exception as value is propagated when the value is read.
   */
  @Test
  public void exceptionPropagated() {
    Entry<Integer, Object> e = new ObjKeyEntry<>();
    ExceptionWrapper<Integer, Object> exceptionWrapper = new ExceptionWrapper<>(
      1, 0, new IllegalStateException("load"),
      info -> new IllegalArgumentException(info.getException()));
    AccessWrapper<Object> wrapper = (AccessWrapper<Object>) AccessWrapper.of(e, exceptionWrapper, 5);
    assertThatThrownBy(wrapper::getValue)
      .isInstanceOf(IllegalArgumentException.class)
      .hasCauseInstanceOf(IllegalStateException.class);
    assertThat(wrapper.getValueNoTouch()).isSameAs(exceptionWrapper);
  }

}
