// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.CacheManager;
import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.core.spi.CacheConfigProvider;
import org.cache2k.core.util.Cache2kVersion;
import org.cache2k.core.log.Log;
import org.cache2k.core.util.Util;
import org.cache2k.api.spi.Cache2kCoreProvider;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * @author Jens Wilke
 */
public class Cache2kCoreProviderImpl implements Cache2kCoreProvider {

  public static final CacheConfigProvider CACHE_CONFIGURATION_PROVIDER =
    Util.resolveSingleProvider(CacheConfigProvider.class, () -> new DummyConfigProvider());

  private final Object lock = new Object();
  private volatile Map<ClassLoader, String> loader2defaultName = Collections.emptyMap();
  private volatile Map<ClassLoader, Map<String, CacheManager>> loader2name2manager =
    Collections.emptyMap();
  private String version;

  {
    extractVersionAndGreet();
  }

  private void extractVersionAndGreet() {
    Log log = Log.getLog(this.getClass());
    version = Cache2kVersion.getVersion();
    StringBuilder sb = new StringBuilder();
    sb.append("cache2k starting. ");
    sb.append("version=");
    sb.append(version);
    boolean assertionsEnabled = false;
    assert assertionsEnabled = true;
    sb.append(", assertions=");
    sb.append(assertionsEnabled);
    log.info(sb.toString());
  }

  public Object getLockObject() {
    return lock;
  }

  @Override
  public void setDefaultManagerName(ClassLoader cl, String s) {
    synchronized (getLockObject()) {
      if (loader2defaultName.containsKey(cl)) {
        throw new IllegalStateException("a CacheManager was already created");
      }
      replaceDefaultName(cl, s);
    }
  }

  @Override
  public String getDefaultManagerName(ClassLoader cl) {
    String n = loader2defaultName.get(cl);
    if (n != null) {
      return n;
    }
    synchronized (getLockObject()) {
      n = CACHE_CONFIGURATION_PROVIDER.getDefaultManagerName(cl);
      if (n == null) {
        n = CacheManager.STANDARD_DEFAULT_MANAGER_NAME;
      }
      replaceDefaultName(cl, n);
    }
    return n;
  }

  private void replaceDefaultName(ClassLoader cl, String s) {
    assert Thread.holdsLock(getLockObject());
    Map<ClassLoader, String> copy = new WeakHashMap<>(loader2defaultName);
    copy.put(cl, s);
    loader2defaultName = copy;
  }

  @Override
  public ClassLoader getDefaultClassLoader() {
    return getClass().getClassLoader();
  }

  @Override
  public CacheManager getManager(ClassLoader cl, String name) {
    CacheManagerImpl.checkName(name);
    if (cl == null) {
      throw new NullPointerException("classloader is null");
    }
    return getManager(cl, name, getDefaultManagerName(cl).equals(name));
  }

  public CacheManager getManager(ClassLoader cl, String name, boolean defaultFallback) {
    CacheManager mgr;
    Map<String, CacheManager> loader2managers = loader2name2manager.get(cl);
    if (loader2managers != null) {
      mgr = loader2managers.get(name);
      if (mgr != null) {
        return mgr;
      }
    }
    synchronized (getLockObject()) {
      loader2managers = loader2name2manager.get(cl);
      if (loader2managers != null) {
        mgr = loader2managers.get(name);
        if (mgr != null) {
          return mgr;
        }
      }
      if (loader2managers != null) {
        loader2managers = new HashMap<>(loader2managers);
      } else {
        loader2managers = new HashMap<>();
      }
      mgr = new CacheManagerImpl(this, cl, name, defaultFallback);
      loader2managers.put(name, mgr);
      Map<ClassLoader, Map<String, CacheManager>> copy =
        new WeakHashMap<>(loader2name2manager);
      copy.put(cl, loader2managers);
      loader2name2manager = copy;
    }
    return mgr;
  }

  /**
   * Called from the manager after a close. Removes the manager from the known managers.
   */
  void removeManager(CacheManager cm) {
    synchronized (getLockObject()) {
      Map<String, CacheManager> name2managers = loader2name2manager.get(cm.getClassLoader());
      assert name2managers != null;
      name2managers = new HashMap<>(name2managers);
      Object removed = name2managers.remove(cm.getName());
      assert removed != null;
      Map<ClassLoader, Map<String, CacheManager>> copy =
        new WeakHashMap<>(loader2name2manager);
      copy.put(cm.getClassLoader(), name2managers);
      loader2name2manager = copy;
    }
  }

  @Override
  public void close(ClassLoader l) {
    for (CacheManager cm : loader2name2manager.get(l).values()) {
      cm.close();
    }
  }

  @Override
  public void close() {
    for (ClassLoader cl : loader2name2manager.keySet()) {
      close(cl);
    }
  }

  @Override
  public void close(ClassLoader cl, String managerName) {
    if (cl == null) {
      cl = getDefaultClassLoader();
    }
    CacheManager cm;
    Map<String, CacheManager> map = loader2name2manager.get(cl);
    if (map == null) { return; }
    cm = map.get(managerName);
    if (cm == null) { return; }
    cm.close();
  }

  @Override
  public <K, V> Cache<K, V> createCache(CacheManager m, Cache2kConfig<K, V> cfg) {
    return new InternalCache2kBuilder<>(cfg, m).build();
  }

  public String getVersion() {
    return version;
  }

  public Cache2kConfig getDefaultConfig(CacheManager mgr) {
    return CACHE_CONFIGURATION_PROVIDER.getDefaultConfig(mgr);
  }

}
