// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.core;

import org.cache2k.api.CacheManager;
import org.cache2k.testing.category.ExclusiveTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.net.URL;
import java.net.URLClassLoader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.api.CacheManager.*;

/**
 * Tests on the manager that need to run exclusively on the VM.
 *
 * @author Jens Wilke
 */
@Category(ExclusiveTests.class)
public class CacheManagerExclusiveIT {

  @Test
  public void setDefaultMangerName() {
    getInstance().close();
    setDefaultName("hello");
    assertThat(getInstance().getName()).isEqualTo("hello");
    assertThat(getDefaultName()).isEqualTo("hello");
  }

  @Test
  public void closeAll() {
    CacheManager cm = getInstance();
    ClassLoader cl1 = new URLClassLoader(new URL[0], this.getClass().getClassLoader());
    ClassLoader cl2 = new URLClassLoader(new URL[0], this.getClass().getClassLoader());
    CacheManager cm1 = getInstance(cl1);
    CacheManager cm2 = getInstance(cl2);
    CacheManager.closeAll();
    assertThat(cm1.isClosed()).isTrue();
    assertThat(cm2.isClosed()).isTrue();
    assertThat(cm.isClosed()).isTrue();
  }

}
