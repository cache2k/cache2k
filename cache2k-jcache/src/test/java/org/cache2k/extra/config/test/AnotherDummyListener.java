// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.api.config.BeanMarker;
import org.cache2k.api.config.CacheBuildContext;
import org.cache2k.api.config.CustomizationSupplier;

/**
 * @author Jens Wilke
 */
public class AnotherDummyListener<K, V> extends BaseDummyListener<K, V> {

  public static class Supplier
    implements BeanMarker, CustomizationSupplier<AnotherDummyListener> {

    @Override
    public AnotherDummyListener supply(CacheBuildContext buildContext) {
      return new AnotherDummyListener();
    }

    private String xy;
    private String value1;

    public String getXy() {
      return xy;
    }

    public void setXy(String v) {
      xy = v;
    }

    public String getValue1() {
      return value1;
    }

    public void setValue1(String v) {
      value1 = v;
    }

  }

}
