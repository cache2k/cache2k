// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.concurrency;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadFactory;

/**
 * Factory which names the threads uniquely. If threads stop the previous numbers
 * will be reused.
 *
 * @author Jens Wilke
 */
public class GlobalThreadFactory implements ThreadFactory {

  private static final ConcurrentMap<String, String> NAMES_RUNNING = new ConcurrentHashMap<>();

  private final String prefix;

  public GlobalThreadFactory(String threadNamePrefix) {
    assert threadNamePrefix != null;
    prefix = threadNamePrefix;
  }

  protected String generateName(int id) {
    return prefix + '-' + id;
  }

  @Override
  public Thread newThread(Runnable r) {
    String name;
    int id = 1;
    for (;;) {
      name = generateName(id);
      if (NAMES_RUNNING.putIfAbsent(name, name) == null) {
        break;
      }
      id++;
    }
    String finalName = name;
    Runnable myRunnable = () -> {
      try {
        r.run();
      } finally {
        NAMES_RUNNING.remove(finalName);
      }
    };
    Thread thr = new Thread(myRunnable);
    thr.setName(name);
    thr.setDaemon(true);
    return thr;
  }

}
