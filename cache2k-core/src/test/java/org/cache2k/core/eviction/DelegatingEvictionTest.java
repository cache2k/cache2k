// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every method of {@link DelegatingEviction} passes the call to its delegate.
 */
@SuppressWarnings({"NullAway", "nullness"})
@Category(FastTests.class)
public class DelegatingEvictionTest {

  @Test
  public void allMethodsDelegate() {
    List<String> calls = new ArrayList<>();
    Eviction recorder = (Eviction) Proxy.newProxyInstance(
      Eviction.class.getClassLoader(), new Class<?>[]{Eviction.class},
      (proxy, method, args) -> {
        calls.add(method.getName());
        return defaultValue(method);
      });
    DelegatingEviction eviction = new DelegatingEviction() {
      @Override
      protected Eviction delegate() {
        return recorder;
      }
    };
    eviction.close(null);
    eviction.submitWithoutTriggeringEviction(null, null);
    eviction.completeEviction(0, null);
    eviction.removeWithoutTriggeringEviction(null, Eviction.REMOVED);
    eviction.updateWeight(null);
    eviction.evictEventuallyBeforeInsertOnSegment(0);
    eviction.evictEventuallyBeforeInsert();
    eviction.evictEventually();
    eviction.evictIdleEntries(1, 0);
    eviction.updateIdleScanClock(0);
    eviction.removeAll();
    eviction.runLocked(() -> null);
    eviction.checkIntegrity(null);
    eviction.getMetrics();
    eviction.isWeigherPresent();
    eviction.changeCapacity(1);
    assertThat(calls).containsExactly(
      "close", "submitWithoutTriggeringEviction", "completeEviction",
      "removeWithoutTriggeringEviction", "updateWeight",
      "evictEventuallyBeforeInsertOnSegment", "evictEventuallyBeforeInsert", "evictEventually",
      "evictIdleEntries", "updateIdleScanClock", "removeAll", "runLocked", "checkIntegrity",
      "getMetrics",
      "isWeigherPresent", "changeCapacity");
  }

  private static Object defaultValue(Method method) {
    Class<?> type = method.getReturnType();
    if (type == long.class) {
      return 0L;
    }
    if (type == boolean.class) {
      return false;
    }
    return null;
  }

}
