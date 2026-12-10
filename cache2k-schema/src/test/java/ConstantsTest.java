// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

import org.cache2k.schema.Constants;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test coverage
 *
 * @author Jens Wilke
 */
public class ConstantsTest {

  @Test
  public void test() {
    assertThat(Constants.SCHEMA_LOCATION).isNotNull();
  }

}
