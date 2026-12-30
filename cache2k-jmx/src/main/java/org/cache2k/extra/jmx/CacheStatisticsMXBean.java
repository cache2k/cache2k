// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.jmx;

import org.cache2k.api.operation.CacheStatistics;

/**
 * The JMX bean is identical to the {@link CacheStatistics} in the API.
 *
 * @author Jens Wilke
 */
public interface CacheStatisticsMXBean extends CacheStatistics {
}
