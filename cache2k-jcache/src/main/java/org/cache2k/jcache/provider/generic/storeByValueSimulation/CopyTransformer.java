// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.generic.storeByValueSimulation;

/**
 * Copy: Transform between identical representation types, but different instances.
 *
 * @author Jens Wilke
 */
public abstract class CopyTransformer<T> implements ObjectTransformer<T, T> {

  @Override
  public T compact(T external) {
    return copy(external);
  }

  @Override
  public T expand(T internal) {
    return copy(internal);
  }

  protected abstract T copy(T o);

}
