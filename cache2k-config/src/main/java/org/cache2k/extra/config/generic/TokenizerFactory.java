// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

import java.io.InputStream;

/**
 * Construct a tokenizer to use.
 *
 * @author Jens Wilke
 * @see ConfigurationTokenizer
 */
public interface TokenizerFactory {

  /**
   * @param source Name of the source, this is used only for exceptions
   * @param in Input stream to read from
   * @param encoding character encoding to use
   * @return the created tokenizer
   */
  ConfigurationTokenizer createTokenizer(String source, InputStream in, String encoding)
    throws Exception;

}
