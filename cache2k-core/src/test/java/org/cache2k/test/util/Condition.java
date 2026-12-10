// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.util;

/**
 * A condition we may wait for.
 *
 * @author Jens Wilke
 */
public interface Condition {

  boolean check();

}
