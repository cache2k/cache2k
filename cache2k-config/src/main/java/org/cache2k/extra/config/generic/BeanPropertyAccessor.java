// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * @author Jens Wilke
 */
public class BeanPropertyAccessor implements TargetPropertyAccessor {

  private static final String[] PREFIX = new String[]{"get", "is"};

  private final Map<String, Method> gettersLookupMap;

  public BeanPropertyAccessor(Class<?> clazz) {
    gettersLookupMap = generateGetterLookupMap(clazz);
  }

  @Override
  public Collection<String> getNames() {
    return gettersLookupMap.keySet();
  }

  @Override
  public Class<?> getType(String propertyName) {
    return gettersLookupMap.get(propertyName).getReturnType();
  }

  @Override
  public Object access(Object target, String propertyName)
    throws InvocationTargetException, IllegalAccessException {
    return gettersLookupMap.get(propertyName).invoke(target);
  }

  static Map<String, Method> generateGetterLookupMap(Class<?> c) {
    Map<String, Method> map = new HashMap<>();
    for (Method m : c.getMethods()) {
      if (m.getReturnType() == Void.TYPE ||
          m.getParameterCount() != 0) {
        continue;
      }
      if (m.getName().equals("getClass")) { continue; }
      for (String prefix : PREFIX) {
        if (m.getName().startsWith(prefix)) {
          String propertyName = generatePropertyName(prefix, m.getName());
          Method m0 = map.put(propertyName, m);
          if (m0 != null) {
            throw new IllegalArgumentException(
              "Ambiguous getter for property '" + propertyName +
                "' in class '" + c.getSimpleName() + "'");
          }
          break;
        }
      }
    }
    return map;
  }

  static String generatePropertyName(String prefix, String s) {
    return changeFirstCharToLowerCase(s.substring(prefix.length()));
  }

  static String changeFirstCharToLowerCase(String v) {
    return Character.toLowerCase(v.charAt(0)) + v.substring(1);
  }

}
