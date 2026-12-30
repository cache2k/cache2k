// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider;

import org.cache2k.api.Cache;
import org.jspecify.annotations.Nullable;
import org.cache2k.api.event.CacheClosedListener;

import javax.management.InstanceNotFoundException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.lang.management.ManagementFactory;
import java.util.concurrent.CompletableFuture;

/**
 * @author Jens Wilke
 */
@SuppressWarnings("WeakerAccess")
public class JCacheJmxSupport implements CacheClosedListener {

  private static final MBeanServer PLATFORM_SERVER = ManagementFactory.getPlatformMBeanServer();
  public static final JCacheJmxSupport SINGLETON = new JCacheJmxSupport();

  private JCacheJmxSupport() { }

  @Override
  public @Nullable CompletableFuture<Void> onCacheClosed(Cache cache) {
    disableStatistics(cache);
    disableJmx(cache);
    return null;
  }

  public void enableStatistics(JCacheAdapter c) {
    MBeanServer mbs = PLATFORM_SERVER;
    String name = createStatisticsObjectName(c.cache);
    try {
       mbs.registerMBean(
         new JCacheJmxStatisticsMXBean(c),
         new ObjectName(name));
    } catch (Exception e) {
      // names are disambiguated, this must always work!
      throw new IllegalStateException("Error registering JMX bean, name='" + name + "'", e);
    }
  }

  public void disableStatistics(Cache c) {
    MBeanServer mbs = PLATFORM_SERVER;
    String name = createStatisticsObjectName(c);
    try {
      mbs.unregisterMBean(new ObjectName(name));
    } catch (InstanceNotFoundException ignore) {
    } catch (Exception e) {
      throw new IllegalStateException("Error unregister JMX bean, name='" + name + "'", e);
    }
  }

  public void enableJmx(Cache c, javax.cache.Cache ca) {
    MBeanServer mbs = PLATFORM_SERVER;
    String name = createJmxObjectName(c);
    try {
       mbs.registerMBean(new JCacheJmxCacheMXBean(ca), new ObjectName(name));
    } catch (Exception e) {
      // names are disambiguated, this must always work!
      throw new IllegalStateException("Error register JMX bean, name='" + name + "'", e);
    }
  }

  public void disableJmx(Cache c) {
    MBeanServer mbs = PLATFORM_SERVER;
    String name = createJmxObjectName(c);
    try {
      mbs.unregisterMBean(new ObjectName(name));
    } catch (InstanceNotFoundException ignore) {
    } catch (Exception e) {
      throw new IllegalStateException("Error unregister JMX bean, name='" + name + "'", e);
    }
  }

  public String createStatisticsObjectName(Cache cache) {
    assert cache != null;
    assert cache.getCacheManager() != null;
    return "javax.cache:type=CacheStatistics," +
          "CacheManager=" + sanitizeName(cache.getCacheManager().getName()) +
          ",Cache=" + sanitizeName(cache.getName());
  }

  public String createJmxObjectName(Cache cache) {
    assert cache != null;
    assert cache.getCacheManager() != null;
    return "javax.cache:type=CacheConfiguration," +
          "CacheManager=" + sanitizeName(cache.getCacheManager().getName()) +
          ",Cache=" + sanitizeName(cache.getName());
  }

  /**
   * Filter illegal chars, same rule as in TCK or RI?
   */
  public static String sanitizeName(String string) {
    return string == null ? "" : string.replaceAll(":|=|\n|,", ".");
  }

}
