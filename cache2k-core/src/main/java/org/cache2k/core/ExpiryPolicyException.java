// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CustomizationException;

/**
 * @author Jens Wilke
 */
public class ExpiryPolicyException extends CustomizationException {

  public ExpiryPolicyException(Throwable cause) {
    super(cause);
  }
}
