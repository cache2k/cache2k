// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

/**
 * The configuration tokenizer reads in a text representation of a configuration in a tokenized
 * form. This abstracts the actual representation and makes it possible to not support only XML.
 *
 * @author Jens Wilke
 */
public interface ConfigurationTokenizer extends SourceLocation {

  String getSource();

  int getLineNumber();

  /**
   * The next item in the configuration or {@code null} if the end is reached.
   */
  Item next() throws Exception;

  interface Item extends SourceLocation {
    String getSource();
    int getLineNumber();
  }

  interface Property extends Item {
    String getName();
    String getValue();
    /** Value is mutable for variable expansion */
    void setValue(String v);
    /** Indicates that variable expansion has occurred. */
    boolean isExpanded();
    void setExpanded(boolean v);
  }

  interface Nest extends Item {
    String getSectionName();
  }

  interface Unnest extends Item { }

  interface End extends Item { }

}
