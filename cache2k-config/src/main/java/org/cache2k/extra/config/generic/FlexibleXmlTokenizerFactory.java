// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.generic;

import java.io.InputStream;

/**
 * Use XmlPullParser for XML parsing if present (on Android) or fall back to Stax for
 * standard Java environments.
 *
 * @author Jens Wilke
 */
public class FlexibleXmlTokenizerFactory implements TokenizerFactory {

  private final TokenizerFactory realTokenizer = detectUsableTokenizer();

  TokenizerFactory detectUsableTokenizer() {
    return new StaxConfigTokenizer.Factory();
  }

  @Override
  public ConfigurationTokenizer createTokenizer(String source, InputStream in, String encoding)
    throws Exception {
    return realTokenizer.createTokenizer(source, in, encoding);
  }

}
