// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.generic.storeByValueSimulation;

import java.io.Serializable;

/**
 * @author Jens Wilke
 */
public class RuntimeCopyTransformer extends CopyTransformer<Object>  {

  SerializableCopyTransformer serializableCopyTransformer;

  public RuntimeCopyTransformer(ClassLoader classLoader) {
    serializableCopyTransformer = new SerializableCopyTransformer(classLoader);
  }

  @SuppressWarnings("unchecked")
  @Override
  public Object copy(Object obj) {
    if (obj == null) {
      return null;
    }
    if (SimpleObjectCopyFactory.isImmutable(obj.getClass())) {
      return obj;
    }
    if (obj instanceof Serializable) {
      return serializableCopyTransformer.copy(obj);
    }
    throw new IllegalArgumentException(
      "Cannot determine copy / marshalling method for: " + obj.getClass().getName());
  }

}
