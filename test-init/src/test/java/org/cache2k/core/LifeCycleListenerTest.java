// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheException;
import org.cache2k.api.CacheManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.cache2k.core.TestLifeCycleListener.FAIL;
import static org.cache2k.core.TestLifeCycleListener.PREFIX;

/**
 * The life cycle listeners that are registered as service get the events of the managers
 * and caches. Exceptions on close are collected and thrown when the manager is closed.
 *
 * @see TestLifeCycleListener
 */
public class LifeCycleListenerTest {

  /*
   * Set the default manager name before any manager is created, the tests of the module run
   * in random order in one JVM, see CacheManagerInitTest
   */
  static {
    CacheManagerInitTest.setupOtherDefaultManagerName();
  }

  private static List<String> events(CacheManager mgr) {
    return TestLifeCycleListener.EVENTS.stream()
      .filter(s -> s.startsWith(mgr.getName() + ": "))
      .map(s -> s.substring(mgr.getName().length() + 2))
      .collect(Collectors.toList());
  }

  @Test
  public void events() {
    CacheManager mgr = CacheManager.getInstance(PREFIX + "-events");
    Cache2kBuilder.forUnknownTypes().manager(mgr).name("a").build().close();
    Cache2kBuilder.forUnknownTypes().manager(mgr).name("b").build();
    mgr.close();
    assertThat(events(mgr)).containsExactly(
      "managerCreated",
      "cacheCreated a", "cacheClosed a",
      "cacheCreated b", "cacheClosed b",
      "managerDestroyed");
  }

  /**
   * A cache that fails to close is removed from the manager, the manager closes the other
   * caches and throws the exception.
   */
  @Test
  public void cacheCloseFails() {
    CacheManager mgr = CacheManager.getInstance(PREFIX + "-cacheCloseFails");
    Cache2kBuilder.forUnknownTypes().manager(mgr).name("x" + FAIL).build();
    Cache2kBuilder.forUnknownTypes().manager(mgr).name("y").build();
    assertThatThrownBy(mgr::close)
      .isInstanceOf(CacheException.class)
      .hasRootCauseInstanceOf(IllegalStateException.class)
      .hasRootCauseMessage("cacheClosed x" + FAIL);
    assertThat(mgr.isClosed()).isTrue();
    assertThat(events(mgr)).contains("cacheClosed y", "managerDestroyed");
  }

  @Test
  public void managerDestroyedFails() {
    CacheManager mgr = CacheManager.getInstance(PREFIX + FAIL + "-managerDestroyed");
    Cache2kBuilder.forUnknownTypes().manager(mgr).build();
    assertThatThrownBy(mgr::close)
      .isInstanceOf(CacheException.class)
      .hasRootCauseMessage("managerDestroyed " + mgr.getName());
    assertThat(mgr.isClosed()).isTrue();
    assertThat(events(mgr)).endsWith("managerDestroyed");
  }

}
