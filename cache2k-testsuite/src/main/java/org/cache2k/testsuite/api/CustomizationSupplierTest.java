// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.api;

import org.cache2k.api.config.CustomizationReferenceSupplier;
import org.cache2k.api.config.CustomizationSupplierByClassName;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Validation, equality and hash code of the customization suppliers in the configuration.
 */
@SuppressWarnings({"NullAway", "nullness", "rawtypes"})
@Category(FastTests.class)
public class CustomizationSupplierTest {

  @Test
  public void byClassName_nullRejected() {
    assertThatThrownBy(() -> new CustomizationSupplierByClassName<>(null))
      .isInstanceOf(IllegalArgumentException.class);
    CustomizationSupplierByClassName<Object> supplier = new CustomizationSupplierByClassName<>();
    assertThatThrownBy(supplier::validate)
      .isInstanceOf(IllegalArgumentException.class);
    supplier.setClassName("x.Y");
    supplier.validate();
    assertThat(supplier.getClassName()).isEqualTo("x.Y");
  }

  @Test
  public void byClassName_noBuilder() {
    assertThatThrownBy(() -> new CustomizationSupplierByClassName<>("x.Y").builder())
      .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  public void byClassName_equalsAndHashCode() {
    CustomizationSupplierByClassName<Object> supplier = new CustomizationSupplierByClassName<>("x.Y");
    assertThat(supplier).isEqualTo(supplier);
    assertThat(supplier).isEqualTo(new CustomizationSupplierByClassName<>("x.Y"));
    assertThat(supplier.hashCode()).isEqualTo(new CustomizationSupplierByClassName<>("x.Y").hashCode());
    assertThat(supplier).isNotEqualTo(new CustomizationSupplierByClassName<>("x.Z"));
    assertThat(supplier).isNotEqualTo("x.Y");
    CustomizationSupplierByClassName<Object> unset = new CustomizationSupplierByClassName<>();
    assertThat(unset).isEqualTo(new CustomizationSupplierByClassName<>());
    assertThat(unset.hashCode()).isZero();
    assertThat(unset).isNotEqualTo(supplier);
  }

  @Test
  public void reference_equalsAndHashCode() {
    String obj = "customization";
    CustomizationReferenceSupplier<String> supplier = new CustomizationReferenceSupplier<>(obj);
    assertThat(supplier).isEqualTo(supplier);
    assertThat(supplier).isEqualTo(new CustomizationReferenceSupplier<>(obj));
    assertThat(supplier.hashCode()).isEqualTo(obj.hashCode());
    assertThat(supplier).isNotEqualTo(new CustomizationReferenceSupplier<>("other"));
    assertThat(supplier).isNotEqualTo(obj);
    assertThat(supplier.supply(null)).isSameAs(obj);
  }

}
