// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.tckGlue;

import javax.management.MBeanServer;
import javax.management.MBeanServerBuilder;
import javax.management.MBeanServerDelegate;

/**
 * A tricky MBean server builder which produces an mbean server
 * with id "TckMBeanServer" for any requested server. The platform
 * MBean server becomes available under this name, too, which allows
 * as to pass JCache TCK version 1.0 and hopefully TCK version 1.1.
 *
 * <p>Ideally this class is redundant for TCK version 1.1 onwards.
 *
 * @author Jens Wilke
 */
public class TckMBeanServerBuilder extends MBeanServerBuilder {

  @Override
  public MBeanServerDelegate newMBeanServerDelegate() {
    return new WrapperMBeanServerDelegate();
  }

  @Override
  public MBeanServer newMBeanServer(String defaultDomain, MBeanServer outer,
                                    MBeanServerDelegate delegate) {
    return super.newMBeanServer(defaultDomain, outer, delegate);
  }

  public static class WrapperMBeanServerDelegate extends MBeanServerDelegate {

    public WrapperMBeanServerDelegate() {
    }

    public String getMBeanServerId() {
      return "TckMBeanServer";
    }

    public String getImplementationVersion() {
      return "1.0";
    }

    public String getImplementationVendor() {
      return "cache2k.org";
    }

  }

}
