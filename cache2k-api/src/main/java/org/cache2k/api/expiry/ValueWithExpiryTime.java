// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.api.expiry;

/**
 * Interface to add to a value object if it is possible to derive the
 * expiry time from the value. If no explicit expiry calculator is set
 * and this interface is detected on the value, the expiry requested
 * from the value by the cache.
 *
 * <p>Important caveat: This interface must be present on the configured cache value type to enable
 * the functionality.
 *
 * @author Jens Wilke
 */
public interface ValueWithExpiryTime {

  /**
   * Point in time in milliseconds when the value should expire.
   *
   * @return time of expiry in millis since epoch. See {@link ExpiryTimeValues} for the meaning of
   *          special values.
   * @see ExpiryPolicy
   * @see ExpiryTimeValues
   */
  long getCacheExpiryTime();

}
