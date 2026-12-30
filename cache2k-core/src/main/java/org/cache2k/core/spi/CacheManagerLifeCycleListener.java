// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.spi;

import org.cache2k.api.CacheManager;

/**
 * Service provider interface to hook in manager extensions.
 *
 * @author Jens Wilke; created: 2014-10-09
 */
public interface CacheManagerLifeCycleListener {

  void managerCreated(CacheManager m);

  void managerDestroyed(CacheManager m);

}
