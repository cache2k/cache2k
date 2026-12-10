// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.jcache.provider.generic.storeByValueSimulation;

import javax.cache.CacheException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;

/**
 * Uses serialization to copy the object instances.
 *
 * @author Jens Wilke
 */
public class SerializableCopyTransformer<T> extends CopyTransformer<T> {

  private final ClassLoader classLoader;

  public SerializableCopyTransformer(ClassLoader classLoader) {
    this.classLoader = classLoader;
  }

  @SuppressWarnings("unchecked")
  @Override
  protected T copy(T o) {
    return (T) copySerializableObject(o);
  }

  Object copySerializableObject(Object o) {
    if (o == null) {
      return null;
    }
    try {
      ByteArrayOutputStream bos = new ByteArrayOutputStream();
      ObjectOutputStream out = new ObjectOutputStream(bos);
      out.writeObject(o);
      out.close();
      ByteArrayInputStream bis = new ByteArrayInputStream(bos.toByteArray());
      ObjectInputStream in = new ObjectInputStream(bis) {
        @Override
        protected Class<?> resolveClass(ObjectStreamClass desc)
          throws IOException, ClassNotFoundException {
          String name = desc.getName();
          try {
            return Class.forName(name, false, classLoader);
          } catch (ClassNotFoundException ex) {
            return super.resolveClass(desc);
          }
        }
      };
      return in.readObject();
    } catch (IOException ex) {
      throw new CacheException("Failure to copy object",  ex);
    } catch (ClassNotFoundException ex) {
      throw new CacheException("Failure to copy object",  ex);
    }
  }

}
