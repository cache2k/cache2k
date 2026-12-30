// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.jmx;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.CacheException;
import org.junit.jupiter.api.Test;

import javax.management.MalformedObjectNameException;

import java.lang.management.ManagementFactory;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Unit tests for corner cases
 *
 * @author Jens Wilke
 */
public class LifecycleListenerTest {

  @Test
  public void ignoreDoubleCreateEvent() {
    LifecycleListener listener = LifecycleListener.SUPPLIER.supply(null);
    Cache cache = Cache2kBuilder.forUnknownTypes().build();
    listener.onCacheCreated(cache, null);
    listener.onCacheCreated(cache, null);
  }

  @Test
  public void unregisterUnknown() {
    LifecycleListener.unregisterBean(ManagementFactory.getPlatformMBeanServer(),
      "org.cache2:type=Cache,name=xyz");
  }

  @Test
  public void rethrowExceptions() {
    assertThatCode(() -> LifecycleListener.registerBean(null, null, null))
      .isInstanceOf(CacheException.class);
    assertThatCode(() -> LifecycleListener.unregisterBean(null, null))
      .isInstanceOf(CacheException.class);
  }

  @Test
  public void malformedName() {
    assertThatCode(() -> LifecycleListener.objectName("!@#$%^&*"))
      .getRootCause().isInstanceOf(MalformedObjectNameException.class);
  }

}
