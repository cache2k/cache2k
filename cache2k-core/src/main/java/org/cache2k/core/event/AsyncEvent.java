// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.event;

/**
 * @author Jens Wilke
 */
public abstract class AsyncEvent<K> {

  public abstract K getKey();

  public abstract void execute() throws Exception;

}
