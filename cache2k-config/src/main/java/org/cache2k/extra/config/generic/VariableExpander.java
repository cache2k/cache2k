// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

/**
 * Runs through all properties in the configuration, checks for variable references and expand them.
 *
 * @author Jens Wilke
 */
public interface VariableExpander {

  void expand(ParsedConfiguration cfg);

  interface ExpanderContext {
    ParsedConfiguration getTopLevelConfiguration();
    ParsedConfiguration getCurrentConfiguration();
  }

  interface ValueAccessor {
    /**
     *
     * @param ctx current expander context
     * @param variable name of the variable to retrieve
     * @return the value or null, if nothing known
     * @throws NeedsExpansion if a property is referenced that needs expansion
     */
    String get(ExpanderContext ctx, String variable);
  }

  class NeedsExpansion extends RuntimeException { }

}
