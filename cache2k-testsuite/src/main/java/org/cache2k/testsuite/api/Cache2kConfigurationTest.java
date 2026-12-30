// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.api;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CacheType;
import org.cache2k.api.config.CustomizationSupplier;
import org.cache2k.api.config.CustomizationSupplierByClassName;
import org.cache2k.api.config.ToggleFeature;
import org.cache2k.api.event.CacheEntryOperationListener;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.time.Duration;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.Assert.*;

/**
 * @author Jens Wilke
 */
@Category(FastTests.class)
public class Cache2kConfigurationTest {

  @Test
  public void checkListenerSetters() {
    CustomizationSupplier sup =
      new CustomizationSupplierByClassName<CacheEntryOperationListener>("xy");
    Cache2kConfig cfg = new Cache2kConfig();
    cfg.setAsyncListeners(Collections.singletonList(sup));
    assertEquals(1, cfg.getAsyncListeners().size());
    cfg.setListeners(Collections.singletonList(sup));
    assertEquals(1, cfg.getListeners().size());
    cfg.setLifecycleListeners(Collections.singletonList(sup));
    assertEquals(1, cfg.getLifecycleListeners().size());
    assertTrue(cfg.getLifecycleListeners().iterator().hasNext());
  }

  @Test
  public void toggleFeature() {
    Cache2kBuilder<Integer, Integer> b =
      Cache2kBuilder.of(Integer.class, Integer.class);
    ToggleFeature.enable(b, DummyToggleFeature.class);
    assertTrue(ToggleFeature.isEnabled(b, DummyToggleFeature.class));
    ToggleFeature.extract(b, DummyToggleFeature.class).setEnabled(false);
    assertFalse(ToggleFeature.isEnabled(b, DummyToggleFeature.class));
    ToggleFeature.enable(b, DummyToggleFeature.class);
    assertTrue(ToggleFeature.isEnabled(b, DummyToggleFeature.class));
    DummyToggleFeature other = new DummyToggleFeature();
    b.config().getFeatures().add(other);
    assertNotSame(other, ToggleFeature.extract(b, DummyToggleFeature.class));
  }

  @Test
  public void testEternalConfig() {
    assertTrue("max val means eternal",
      Cache2kBuilder.of(Integer.class, Integer.class)
        .expireAfterWrite(Long.MAX_VALUE, TimeUnit.MILLISECONDS)
        .config().getExpireAfterWrite().equals(Cache2kConfig.EXPIRY_ETERNAL));
  }


  @Test
  public void of_classes() {
    Cache2kConfig<Integer, String> cfg = Cache2kConfig.of(Integer.class, String.class);
    assertThat(cfg.getKeyType()).isEqualTo(CacheType.of(Integer.class));
    assertThat(cfg.getValueType()).isEqualTo(CacheType.of(String.class));
  }

  @Test
  public void of_cacheTypes() {
    Cache2kConfig<Integer, String> cfg =
      Cache2kConfig.of(CacheType.of(Integer.class), CacheType.of(String.class));
    assertThat(cfg.getKeyType()).isEqualTo(CacheType.of(Integer.class));
    assertThat(cfg.getValueType()).isEqualTo(CacheType.of(String.class));
  }

  @Test
  public void setFeatures_adds() {
    Cache2kConfig<Integer, Integer> cfg = new Cache2kConfig<>();
    assertThat(cfg.hasFeatures()).isFalse();
    cfg.setFeatures(Collections.singleton(new DummyToggleFeature()));
    assertThat(cfg.hasFeatures()).isTrue();
    assertThat(cfg.getFeatures()).containsExactly(new DummyToggleFeature());
  }

  @Test
  public void negativeDuration_rejected() {
    Cache2kConfig<Integer, Integer> cfg = new Cache2kConfig<>();
    assertThatThrownBy(() -> cfg.setExpireAfterWrite(Duration.ofMillis(-1)))
      .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  public void toggleFeature_absentAndToString() {
    Cache2kBuilder<Integer, Integer> b = Cache2kBuilder.of(Integer.class, Integer.class);
    assertThat(ToggleFeature.extract(b, DummyToggleFeature.class)).isNull();
    assertThat(ToggleFeature.isEnabled(b, DummyToggleFeature.class)).isFalse();
    DummyToggleFeature feature = ToggleFeature.enable(b, DummyToggleFeature.class);
    assertThat(feature.toString()).isEqualTo("DummyToggleFeature{enabled}");
    feature.setEnable(false);
    assertThat(feature.toString()).isEqualTo("DummyToggleFeature{disabled}");
    ToggleFeature.disable(b, DummyToggleFeature.class);
    assertThat(ToggleFeature.extract(b, DummyToggleFeature.class)).isNull();
  }

  @Test
  public void toggleFeature_withoutDefaultConstructor() {
    Cache2kBuilder<Integer, Integer> b = Cache2kBuilder.of(Integer.class, Integer.class);
    assertThatThrownBy(() -> ToggleFeature.enable(b, NoDefaultConstructorFeature.class))
      .isInstanceOf(LinkageError.class);
  }

  /**
   * Setup via a configuration bean and its builder. The builder of the cache configuration
   * modifies the same configuration.
   */
  @Test
  public void setupViaConfigBean() {
    Cache2kBuilder<Integer, Integer> b = Cache2kBuilder.of(Integer.class, Integer.class);
    b.setup(Cache2kBuilder::config, cb -> cb.entryCapacity(4711));
    assertThat(b.config().getEntryCapacity()).isEqualTo(4711);
  }

  @Test
  public void boostConcurrency() {
    Cache2kBuilder<Integer, Integer> b = Cache2kBuilder.of(Integer.class, Integer.class);
    assertThat(b.config().isBoostConcurrency()).isFalse();
    b.boostConcurrency(true);
    assertThat(b.config().isBoostConcurrency()).isTrue();
  }

  public static class NoDefaultConstructorFeature extends ToggleFeature {

    public NoDefaultConstructorFeature(String ignored) { }

    @Override
    protected <K, V> void doEnlist(CacheBuildContext<K, V> ctx) { }

  }

}
