// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package test;

import org.cache2k.core.log.Log;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Jens Wilke
 */
public class Slf4jLogTest {

  /**
   * Expect Slf4j is active
   */
  @Test
  public void usingSlf4j() {
    assertThat(Log.getLog("any").getClass()).isEqualTo(Log.Slf4jLogger.class);
  }

  /**
   * Test all relevant log methods via a simple proxy
   */
  @Test
  public void slf4jAdapter() {
    InvocationsRecorder recorder = new InvocationsRecorder();
    //noinspection unchecked
    Log log = new Log.Slf4jLogger(recorder.getProxy(Logger.class));
    assertThat(log.isDebugEnabled()).isTrue();
    assertThat(log.isInfoEnabled()).isTrue();
    Exception ex = new IllegalMonitorStateException();
    log.debug("debug");
    log.debug("debug", ex);
    log.info("info");
    log.info("info", ex);
    log.warn("warn");
    log.warn("warn", ex);
    String exceptionString = ex.getClass().getName();
    assertThat(recorder.getRecording()).isEqualTo("isDebugEnabled()\n" +
      "isInfoEnabled()\n" +
      "debug(\"debug\")\n" +
      "debug(\"debug\"" + exceptionString + ")\n" +
      "info(\"info\")\n" +
      "info(\"info\")\n" +
      "warn(\"warn\")\n" +
      "warn(\"warn\"" + exceptionString + ")\n");
  }

  static class InvocationsRecorder {

    private final StringBuilder recording = new StringBuilder();

    @SuppressWarnings("unchecked")
    public <T> T getProxy(Class<T>... types) {
      InvocationHandler h = (proxy, method, args) -> {
        recording.append(method.getName());
        recording.append('(');
        if (args != null) {
          for (Object o : args) {
            if (o instanceof String) {
              recording.append('"').append(o).append('"');
            } else {
              recording.append(o);
            }
          }
        }
        recording.append(')');
        recording.append('\n');
        if (Boolean.class.equals(method.getReturnType()) ||
          Boolean.TYPE.equals(method.getReturnType())) {
          //noinspection SuspiciousInvocationHandlerImplementation
          return Boolean.TRUE;
        } else if (method.getReturnType() != Void.TYPE) {
          throw new IllegalArgumentException("unsupported return type: " + method.getReturnType());
        }
        //noinspection SuspiciousInvocationHandlerImplementation
        return null;
      };
      return (T) Proxy.newProxyInstance(this.getClass().getClassLoader(), types, h);
    }

    public String getRecording() {
      return recording.toString();
    }

  }

}
