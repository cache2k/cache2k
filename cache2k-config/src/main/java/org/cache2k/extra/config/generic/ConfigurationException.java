// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

import org.cache2k.api.CacheException;

/**
 * Exception indicating something is wrong with the external (XML) configuration.
 * We do not use this exception inside the API and core package, instead
 * {@link IllegalArgumentException} is used.
 *
 * @author Jens Wilke
 */
public class ConfigurationException extends CacheException {

  public ConfigurationException(String message) {
    super(message);
  }

  public ConfigurationException(String message, Throwable cause) {
    super(message, cause);
  }

  public ConfigurationException(String message, String source) {
    super(message + " at " + source);
  }

  public ConfigurationException(String message, SourceLocation location) {
    super(message + " (" + location.getSource() + ":" + location.getLineNumber() + ")");
  }

}
