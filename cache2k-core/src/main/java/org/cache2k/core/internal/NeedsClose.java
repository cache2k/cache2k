// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.internal;

/**
 * Internal cache component that holds resources and needs a proper close.
 *
 * @author Jens Wilke
 */
public interface NeedsClose {

  void close(InternalCacheCloseContext closeContext);

}
