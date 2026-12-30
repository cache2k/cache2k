// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.api;

import org.cache2k.api.config.CacheType;
import org.cache2k.api.config.CacheTypeCapture;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Equality, hash code and defaults of the type descriptors.
 *
 * @see CacheType
 * @see CacheTypeCapture
 */
@SuppressWarnings({"NullAway", "nullness", "rawtypes"})
@Category(FastTests.class)
public class CacheTypeContractTest {

  @Test
  public void classType_equalsAndHashCode() {
    CacheType<String> type = CacheType.of(String.class);
    assertThat(type).isEqualTo(type);
    assertThat(type).isEqualTo(CacheType.of(String.class));
    assertThat(type.hashCode()).isEqualTo(CacheType.of(String.class).hashCode());
    assertThat(type).isNotEqualTo(CacheType.of(Integer.class));
    assertThat(type).isNotEqualTo(null);
    assertThat(type).isNotEqualTo("String");
  }

  @Test
  public void classType_defaults() {
    CacheType<String> type = CacheType.of(String.class);
    assertThat(type.getComponentType()).isNull();
    assertThat(type.getTypeArguments()).isNull();
    assertThat(type.hasTypeArguments()).isFalse();
    assertThat(type.isArray()).isFalse();
    assertThat(type.getTypeName()).isEqualTo("String");
  }

  @Test
  public void classType_rejectsArray() {
    assertThatThrownBy(() -> new CacheTypeCapture.OfClass<>(int[].class))
      .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  public void arrayType_equalsAndHashCode() {
    CacheType<?> type = CacheType.of(String[].class);
    assertThat(type.isArray()).isTrue();
    assertThat(type.getType()).isNull();
    assertThat(type).isEqualTo(type);
    assertThat(type).isEqualTo(CacheType.of(String[].class));
    assertThat(type.hashCode()).isEqualTo(CacheType.of(String[].class).hashCode());
    assertThat(type).isNotEqualTo(CacheType.of(Integer[].class));
    assertThat(type).isNotEqualTo(CacheType.of(String.class));
    assertThat(type).isNotEqualTo(null);
  }

  @Test
  public void genericType_equalsAndHashCode() {
    CacheType<?>[] arguments =
      new CacheTypeCapture<Map<String, List<Integer>>>() { }.getTypeArguments();
    CacheType<?> listOfInteger = arguments[1];
    CacheType<?> same = new CacheTypeCapture<Map<Long, List<Integer>>>() { }.getTypeArguments()[1];
    CacheType<?> other = new CacheTypeCapture<Map<Long, List<String>>>() { }.getTypeArguments()[1];
    CacheType<?> otherRaw =
      new CacheTypeCapture<Map<Long, Map<Integer, Integer>>>() { }.getTypeArguments()[1];
    assertThat(arguments[0]).isEqualTo(CacheType.of(String.class));
    assertThat(listOfInteger).isEqualTo(listOfInteger);
    assertThat(listOfInteger).isEqualTo(same);
    assertThat(listOfInteger.hashCode()).isEqualTo(same.hashCode());
    assertThat(listOfInteger).isNotEqualTo(other);
    assertThat(listOfInteger).isNotEqualTo(otherRaw);
    assertThat(listOfInteger).isNotEqualTo(null);
    assertThat(listOfInteger.getTypeName()).isEqualTo("java.util.List<Integer>");
    assertThat(listOfInteger.getComponentType()).isNull();
  }

  /**
   * A capture compares as its descriptor: captures and descriptors of the same type are equal
   * in both directions and have the same hash code.
   */
  @Test
  public void capture_equalsDescriptorAndCapture() {
    CacheTypeCapture<List<Integer>> capture = new CacheTypeCapture<List<Integer>>() { };
    CacheTypeCapture<List<Integer>> sameCapture = new CacheTypeCapture<List<Integer>>() { };
    CacheType<?> descriptor =
      new CacheTypeCapture.OfGeneric<>(List.class, new CacheType<?>[]{CacheType.of(Integer.class)});
    assertThat(capture).isEqualTo(capture);
    assertThat(capture).isEqualTo(sameCapture);
    assertThat(sameCapture).isEqualTo(capture);
    assertThat(capture).isEqualTo(descriptor);
    assertThat(descriptor).isEqualTo(capture);
    assertThat(capture.hashCode()).isEqualTo(sameCapture.hashCode());
    assertThat(capture.hashCode()).isEqualTo(descriptor.hashCode());
    assertThat(capture.toString()).isEqualTo(descriptor.toString());
    assertThat(capture).isNotEqualTo(new CacheTypeCapture<List<String>>() { });
    assertThat(capture).isNotEqualTo(null);
  }

  @Test
  public void capture_classAndArray() {
    assertThat(new CacheTypeCapture<String>() { }).isEqualTo(CacheType.of(String.class));
    assertThat(CacheType.of(String.class)).isEqualTo(new CacheTypeCapture<String>() { });
    assertThat(new CacheTypeCapture<String[]>() { }).isEqualTo(CacheType.of(String[].class));
    assertThat(CacheType.of(String[].class)).isEqualTo(new CacheTypeCapture<String[]>() { });
    assertThat(new CacheTypeCapture<String>() { }).isNotEqualTo(new CacheTypeCapture<Integer>() { });
  }

  @Test
  public void genericTypeWithoutArguments_typeNameRejected() {
    CacheType<?> type = new CacheTypeCapture.OfGeneric<>(List.class, new CacheType<?>[0]);
    assertThatThrownBy(type::getTypeName).isInstanceOf(IllegalArgumentException.class);
  }

}
