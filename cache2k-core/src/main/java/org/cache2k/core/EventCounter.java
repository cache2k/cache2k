// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

/**
 * @author Jens Wilke
 */
public interface EventCounter {

  void loadStart();

  void load();
  void load(int cnt);
  long getLoadCount();
  void write();
  void write(int cnt);
  long getWriteCount();

}
