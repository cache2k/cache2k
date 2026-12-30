// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.stress.StressTestingBase;
import org.cache2k.api.Cache;
import org.cache2k.testing.category.SlowTests;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.cache2k.stress.Operations.*;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Jens Wilke; created: 2014-10-12
 */
@Category(SlowTests.class)
public class OperationsIT extends StressTestingBase {

  @Test(expected = AssertionError.class)
  public void testWrongValue() {
    List<Operation> ops = new ArrayList<>();
    ops.add(new Put(1,2));
    ops.add(new GetIdent(2));
    ops.add(new Peek(3));
    makeCheckLists(ops);
    Cache c = freshCache(new StressTestingBase.IdentIntSource(), 100);
    c.put(1,5);
    checkAll(c, ops);
  }

  @Test
  public void testValueOkay() {
    List<Operation> ops = new ArrayList<>();
    ops.add(new Put(1,2));
    Operation op;
    ops.add(op = new GetIdent(2));
    ops.add(new Peek(3));
    ops.add(new Put(1, 5));
    makeCheckLists(ops);
    Cache c = freshCache(new StressTestingBase.IdentIntSource(), 100);
    c.put(1,5);
    op.perform(c); // c.get(2);
    checkAll(c, ops);
  }

  @Test
  public void testClearAndPeekOkay() {
    List<Operation> ops = new ArrayList<>();
    ops.add(new Put(1,2));
    ops.add(new GetIdent(2));
    ops.add(new Peek(3));
    ops.add(new Put(1,5));
    ops.add(new Clear());
    makeCheckLists(ops);
    Cache c = freshCache(new StressTestingBase.IdentIntSource(), 100);
    checkAll(c, ops);
  }

  @Test(expected = AssertionError.class)
  public void testNoClearAndPeekFails() {
    List<Operation> ops = new ArrayList<>();
    ops.add(new Put(1,2));
    ops.add(new GetIdent(2));
    ops.add(new Peek(3));
    ops.add(new Put(1,5));
    ops.add(new Clear());
    makeCheckLists(ops);
    Cache c = freshCache(new StressTestingBase.IdentIntSource(), 100);
    c.put(7,3);
    checkAll(c, ops);
  }

  @Test
  public void testPutConflict() {
    List<Operation> ops = new ArrayList<>();
    Operation op1 = new Put(1, 123);
    Operation op2 = new Put(1, 456);
    ops.add(op1);
    ops.add(op2);
    makeCheckLists(ops);
    assertThat(op1.conflictList.size()).isEqualTo(1);
  }

  /**
   * Yields: Put{key=2, value=123}: expecting one success on the non conflict list
   */
  @Test(expected = AssertionError.class) @Ignore("maybe we can check on disjunct clusters....")
  public void testCheck() {
    List<Operation> ops = new ArrayList<>();
    ops.add(new Put(1, 123));
    ops.add(new Put(1, 456));
    ops.add(new Put(2, 123));
    makeCheckLists(ops);
    Cache c = freshCache(new StressTestingBase.IdentIntSource(), 100);
    c.put(2, 123);
    checkAll(c, ops);
  }



  @Test // (expected = AssertionError.class)
  public void testAnother() {
    List<Operation> ops = new ArrayList<>();
    ops.add(new Clear());
    ops.add(new Put(1, 456));
    ops.add(new Put(2, 123));
    makeCheckLists(ops);
    Cache c = freshCache(new StressTestingBase.IdentIntSource(), 100);
    c.put(2, 123);
    checkAll(c, ops);
  }

}
