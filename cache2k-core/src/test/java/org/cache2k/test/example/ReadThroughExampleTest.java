// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.example;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.junit.After;
import org.junit.Test;

/**
 * Example of read through operation with a composite key constructed by
 * string concatenation.
 *
 * @author Jens Wilke
 */
public class ReadThroughExampleTest {

  Cache<String, String> routeToAirline = new Cache2kBuilder<String, String>() { }
    .name(this + "-routeToAirline")
    .eternal(true)
    .loader(key -> {
      String[] port = key.split("-");
      return findFavoriteAirline(port[0], port[1]);
    })
    .build();

  @After
  public void tearDown() {
    routeToAirline.close();
  }

  /**
   * expansive operation to find the best airline for this route
   * for example, ask all friends...
   */
  private String findFavoriteAirline(String origin, String destination) {
    return "People Air";
  }

  public String lookupFavoriteAirline(String origin, String destination) {
    String route = origin + "-" + destination;
    return routeToAirline.get(route);
  }

  @Test
  public void test() {
    lookupFavoriteAirline("MUC", "JFK");
  }

}
