// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.config;

import org.jspecify.annotations.Nullable;

import java.util.AbstractCollection;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Container for configuration objects. The container preserves the order of the sections
 * and checks that one type is only added once.
 *
 * @author Jens Wilke
 * @see ConfigWithSections
 */
public class SectionContainer extends AbstractCollection<ConfigSection<?, ?>>
  implements Collection<ConfigSection<?, ?>> {

  @SuppressWarnings("rawtypes")
  private final Map<Class, ConfigSection<?, ?>> class2section = new HashMap<>();

  /**
   * Add a new configuration section to the container.
   *
   * @throws IllegalArgumentException if same type is already present and a singleton
   * @return always {@code true}
   */
  @SuppressWarnings("unchecked")
  @Override
  public boolean add(ConfigSection<?, ?> section) {
    if (getSection(section.getClass()) !=  null) {
      throw new IllegalArgumentException(
        "Section of same type already inserted: " + section.getClass().getName());
    }
    class2section.put(section.getClass(), section);
    return true;
  }

  /**
   * Retrieve a single section from the container.
   */
  public <T extends ConfigSection<T, ?>> T getSection(Class<T> sectionType, T defaultFallback) {
    ConfigSection<?, ?> section = class2section.get(sectionType);
    return section != null ? sectionType.cast(section) : defaultFallback;
  }

  public @Nullable <T extends ConfigSection<T, ?>> T getSection(Class<T> sectionType) {
    ConfigSection<?, ?> section = class2section.get(sectionType);
    return sectionType.cast(section);
  }

  @Override
  public Iterator<ConfigSection<?, ?>> iterator() {
    return class2section.values().iterator();
  }

  @Override
  public int size() {
    return class2section.size();
  }

  public String toString() {
    return getClass().getSimpleName() + class2section.values();
  }

}

