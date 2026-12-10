// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.log;

/**
 * Service provider interface to implement to reroute cache2k logging to
 * another log implementation.
 *
 * @author Jens Wilke
 */
public interface LogFactory {

  Log getLog(String s);

}
