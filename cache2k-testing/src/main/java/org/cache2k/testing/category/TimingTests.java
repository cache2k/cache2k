// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testing.category;

/**
 * Mark test that checks some timing. This test may only run on an unloaded machine and not
 * in parallel with other tests. In general tests like this should be avoided. Timing
 * dependent tests may go into the {@link SlowTests}, too, in case the test copes with the
 * fact that the CPU might get no processing time for an indefinite amount of time.
 */
public interface TimingTests {
}
