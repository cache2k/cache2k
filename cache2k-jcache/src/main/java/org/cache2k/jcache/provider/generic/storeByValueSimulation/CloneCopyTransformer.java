// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.generic.storeByValueSimulation;

import javax.cache.CacheException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Implement copy via reflective call to a clone method (needs to be public).
 *
 * @author Jens Wilke
 */
public class CloneCopyTransformer<T> extends CopyTransformer<T> {

  Method cloneMethod;

  public CloneCopyTransformer(Method cloneMethod) {
    assert cloneMethod != null;
    this.cloneMethod = cloneMethod;
  }

  @SuppressWarnings("unchecked")
  @Override
  protected T copy(T o) {
    if (o == null) {
      return null;
    }
    try {
      return (T) cloneMethod.invoke(o);
    } catch (IllegalAccessException e) {
      throw new CacheException("Failure to copy via clone", e);
    } catch (InvocationTargetException e) {
      throw new CacheException("Failure to copy via clone", e);
    }
  }

}
