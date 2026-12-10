// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

import java.lang.reflect.InvocationTargetException;
import java.util.Collection;

/**
 * @author Jens Wilke
 */
public interface TargetPropertyAccessor {

  Collection<String> getNames();

  Class<?> getType(String propertyName);

  Object access(Object target, String propertyName) throws InvocationTargetException, IllegalAccessException;

}
