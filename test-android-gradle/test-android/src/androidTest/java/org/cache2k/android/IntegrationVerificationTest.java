// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.android;

import org.junit.jupiter.api.Test;

/**
 * Verify the integration between Cache2k and the Android environment
 * by checking if the classpath is correctly populated with cache2k's codebase.
 * <p>
 * The presence of this test will make the module's test suite non-empty,
 * causing transitive tests from JAR dependencies to be executed as well.
 * If this one didn't exist, no other test would be executed by Gradle either.
 *
 * @author Marcel Schnelle
 */
class IntegrationVerificationTest {

  @Test
  void test() throws Exception {
    Class.forName("org.cache2k.api.CacheManager");
  }
}
