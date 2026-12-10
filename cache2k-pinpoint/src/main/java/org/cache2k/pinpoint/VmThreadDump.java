// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;

/**
 * Generate a thread dump covering the whole VM. Useful for debugging.
 * Inspired from: http://crunchify.com/how-to-generate-java-thread-dump-programmatically/
 *
 * @author Jens Wilke
 */
public class VmThreadDump {

  public static String generateThreadDump() {
    StringBuilder sb = new StringBuilder();
    ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
    ThreadInfo[] infos =
      threadMXBean.getThreadInfo(threadMXBean.getAllThreadIds(), Integer.MAX_VALUE);
    for (ThreadInfo info : infos) {
      sb.append("Thread \"");
      sb.append(info.getThreadName());
      sb.append("\" ");
      Thread.State _state = info.getThreadState();
      sb.append(_state);
      StackTraceElement[] stackTraceElements = info.getStackTrace();
      for (StackTraceElement stackTraceElement : stackTraceElements) {
        sb.append("\n    at ");
        sb.append(stackTraceElement);
      }
      sb.append("\n\n");
    }
    return sb.toString();
  }

}
