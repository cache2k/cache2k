// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.generic.storeByValueSimulation;

/**
 * @author Jens Wilke
 */
public interface ObjectTransformer<E, I> {

  ObjectTransformer IDENT_TRANSFORM = new ObjectTransformer<Object, Object>() {

    @Override
    public Object expand(Object internal) {
      return internal;
    }

    @Override
    public Object compact(Object external) {
      return external;
    }
  };

  E expand(I internal);
  I compact(E external);

}
