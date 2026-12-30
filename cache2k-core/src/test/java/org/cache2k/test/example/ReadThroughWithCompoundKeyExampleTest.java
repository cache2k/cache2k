// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.test.example;

import net.jcip.annotations.NotThreadSafe;
import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.junit.After;
import org.junit.Test;

/**
 * @author Jens Wilke
 */
@NotThreadSafe
public class ReadThroughWithCompoundKeyExampleTest {

  Cache<Route, String> routeToAirline = new Cache2kBuilder<Route, String>() { }
    .name(this + "-routeToAirline")
    .eternal(true)
    .loader(key -> findFavoriteAirline(key.getOrigin(), key.getDestination()))
    .build();

  @After
  public void tearDown() {
    routeToAirline.close();
  }

  private String findFavoriteAirline(String origin, String destination) {
    return "People Air";
  }

  public String lookupFavoirteAirline(String origin, String destination) {
    return routeToAirline.get(new Route(origin, destination));
  }

  @Test
  public void test() {
    lookupFavoirteAirline("MUC", "JFK");
  }

  static final class Route {
    private final String origin;
    private final String destination;

    Route(String origin, String destination) {
      this.destination = destination;
      this.origin = origin;
    }

    public String getOrigin() {
      return origin;
    }

    public String getDestination() {
      return destination;
    }

    @Override
    public boolean equals(Object other) {
      if (this == other) return true;
      if (other == null || getClass() != other.getClass()) return false;
      Route route = (Route) other;
      if (!origin.equals(route.origin)) return false;
      return destination.equals(route.destination);
    }

    @Override
    public int hashCode() {
      int hashCode = origin.hashCode();
      hashCode = 31 * hashCode + destination.hashCode();
      return hashCode;
    }
  }

}
