// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.lincheck;

import java.util.HashMap;
import java.util.Map;

/**
 * Sequential specification: what the cache does without eviction and expiry.
 */
public class MapModel extends MapOperations {

  private final Map<Integer, Integer> map = new HashMap<>();

  @Override
  public Integer peek(int key) { return map.get(key); }

  @Override
  public boolean containsKey(int key) { return map.containsKey(key); }

  @Override
  public void put(int key, int value) { map.put(key, value); }

  @Override
  public boolean putIfAbsent(int key, int value) { return map.putIfAbsent(key, value) == null; }

  @Override
  public Integer peekAndPut(int key, int value) { return map.put(key, value); }

  @Override
  public boolean replace(int key, int value) { return map.replace(key, value) != null; }

  @Override
  public boolean replaceIfEquals(int key, int oldValue, int newValue) {
    return map.replace(key, oldValue, newValue);
  }

  @Override
  public void remove(int key) { map.remove(key); }

  @Override
  public boolean containsAndRemove(int key) { return map.remove(key) != null; }

  @Override
  public Integer computeIfAbsent(int key, int value) {
    return map.computeIfAbsent(key, k -> value);
  }

  @Override
  public Integer increment(int key) { return map.merge(key, 1, Integer::sum); }

}
