// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CustomizationException;

/**
 * Exception happened in the resilience policy. This exception is usually propagated
 * by a CacheLoaderException and suppresses a load exception.
 *
 * @author Jens Wilke
 */
public class ResiliencePolicyException extends CustomizationException {

  public ResiliencePolicyException(Throwable cause) {
    super("loader exception suppressed", cause);
  }

}
