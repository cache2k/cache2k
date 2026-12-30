// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.eviction;

import org.cache2k.core.internal.InternalCacheCloseContext;

/**
 * Merges in idle scanning to eviction.
 *
 * @author Jens Wilke
 */
public class IdleScanEviction extends DelegatingEviction {

  private final IdleScan idleScan;
  private final Eviction eviction;

  public IdleScanEviction(Eviction eviction, IdleScan idleScan) {
    this.idleScan = idleScan;
    this.eviction = eviction;
  }

  @Override
  protected Eviction delegate() {
    return eviction;
  }

  @Override
  public void close(InternalCacheCloseContext closeContext) {
    idleScan.close(closeContext);
    super.close(closeContext);
  }

  @Override
  public String toString() {
    return idleScan.toString() + ", " + super.toString();
  }

  @Override
  public String toStringLocked() {
    return idleScan.toString() + ", " + super.toStringLocked();
  }

}
