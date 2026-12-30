// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

/**
 * Marker for cache configuration beans. The marker is not mandatory.
 *
 * <p>Every bean that is used in a cache configuration should adhere to the Java Beans standard.
 * The objects need to be serializable since this is used to copy the default configuration.
 *
 * @author Jens Wilke
 */
public interface ConfigBean
  <SELF extends ConfigBean<SELF, B>, B extends ConfigBuilder<B, SELF>>
  extends BeanMarker {

  B builder();

}
