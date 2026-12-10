// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.support;

/**
 * @author Jens Wilke
 */
public class TestContext<K, V> {

  public static final TestContext<Integer, Integer> DEFAULT =
    new TestContext<>(DataType.INT_KEYS, DataType.INT_VALUES);

  private final DataType<K> keys;
  private final DataType<V> values;

  public TestContext(DataType<K> keys, DataType<V> values) {
    this.keys = keys;
    this.values = values;
  }

  public DataType<K> getKeys() {
    return keys;
  }

  public DataType<V> getValues() {
    return values;
  }

}
