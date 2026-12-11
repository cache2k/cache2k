// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.generic.storeByValueSimulation;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * For immutable objects we just pass the reference through, other objects need to be
 * copied with clone or serialization.
 *
 * @author Jens Wilke
 */
public class SimpleObjectCopyFactory implements ObjectCopyFactory {

  @Override
  public <T> ObjectTransformer<T, T> createCopyTransformer(Class<T> clazz) {
    return createCopyTransformer(clazz, this.getClass().getClassLoader());
  }

  @SuppressWarnings("unchecked")
  @Override
  public <T> ObjectTransformer<T, T> createCopyTransformer(
    Class<T> clazz, ClassLoader classLoader) {
    if (isImmutable(clazz)) {
      return ObjectTransformer.IDENT_TRANSFORM;
    }
    Method m = extractPublicClone(clazz);
    if (m != null) {
      return new CloneCopyTransformer<T>(m);
    }
    if (Serializable.class.isAssignableFrom(clazz)) {
      return new SerializableCopyTransformer(classLoader);
    }

    return null;
  }

  static boolean isImmutable(Class<?> clazz) {
    return
        String.class == clazz ||
        Number.class.isAssignableFrom(clazz);
  }

  static Method extractPublicClone(Class<?> clazz) {
    if (Cloneable.class.isAssignableFrom(clazz)) {
      Method m = null;
      try {
        m = clazz.getMethod("clone");
        if (Modifier.isPublic(m.getModifiers())) {
          return m;
        }
      } catch (NoSuchMethodException e) {
        // fall through
      }
    }
    return null;
  }

}
