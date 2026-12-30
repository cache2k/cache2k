// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.provider;

import org.cache2k.api.config.Cache2kConfig;
import org.cache2k.api.config.Cache2kManagerConfig;
import org.cache2k.extra.config.generic.ParsedConfiguration;

import java.util.Map;

/**
 * Manager configuration context containing the default configuration and
 * global properties.
 *
 * @author Jens Wilke
 */
public class ConfigurationContext {

  private final Cache2kManagerConfig managerConfiguration =
    new Cache2kManagerConfig();
  private boolean configurationPresent = false;
  private ClassLoader classLoader;
  private Cache2kConfig<?, ?> defaultManagerConfiguration;
  private Map<String, String> predefinedSectionTypes;
  private ParsedConfiguration templates;

  public Cache2kConfig<?, ?> getDefaultManagerConfiguration() {
    return defaultManagerConfiguration;
  }

  public void setDefaultManagerConfiguration(Cache2kConfig<?, ?> v) {
    defaultManagerConfiguration = v;
  }

  public boolean isConfigurationPresent() {
    return configurationPresent;
  }

  public void setConfigurationPresent(boolean v) {
    configurationPresent = v;
  }

  public ClassLoader getClassLoader() {
    return classLoader;
  }

  public void setClassLoader(ClassLoader v) {
    classLoader = v;
  }

  public Map<String, String> getPredefinedSectionTypes() {
    return predefinedSectionTypes;
  }

  public void setPredefinedSectionTypes(Map<String, String> v) {
    predefinedSectionTypes = v;
  }

  public ParsedConfiguration getTemplates() {
    return templates;
  }

  public void setTemplates(ParsedConfiguration v) {
    templates = v;
  }

  public Cache2kManagerConfig getManagerConfiguration() {
    return managerConfiguration;
  }

}
