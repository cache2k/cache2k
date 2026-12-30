// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.stress;

import org.cache2k.api.Cache;

import static java.lang.System.err;
import static org.assertj.core.api.Assertions.fail;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * @author Jens Wilke; created: 2014-09-19
 */
public class Operations {

  static boolean DEBUG = false;
  static boolean CHECK_DEBUG = false;

  static void printOps(PrintStream out, Cache c, List<Operation> ops) {
    int idx = 0;
    for (Operation op : ops) {
      // boolean _checkResult = op.check(c);
      boolean _checkResultThread0 = op.check[0];
      // boolean _mismatch = _checkResult != _checkResultThread0;
      out.println(idx++ + ": " + op + " : " + op.isMutation() + " => " + _checkResultThread0);
    }
  }

  static int checkAll(Cache c, List<Operation> ops) {
    for (Operation o : ops) {
      o.enter = new int[1];
      o.result = new boolean[1];
      o.check = new boolean[1];
    }
    recordCheckState(c, 0, ops);
    return checkAll(c, 0, ops);
  }

  static void checkConsistentResult(List<Operation> ops) {
    for (Operation o : ops) {
      boolean[] ba = o.check;
      boolean f = ba[0];
      for (int i = 1; i < ba.length; i++) {
        if (ba[i] != f) {
          fail(o + ": result check inconsistent among threads");
        }
      }
    }
  }

  static void recordCheckState(Cache c, int _threadIndex, List<Operation> ops) {
    for (Operation o : ops) {
      o.check[_threadIndex] = o.check(c);
    }
  }

  static int checkAll(Cache c, int _threadIndex, List<Operation> ops) {
    int cnt = 0;
    for (Operation o : ops) {
      if (o.checkComplete(_threadIndex, c)) {
        cnt++;
      }
    }
    if (cnt == 0) {
      fail("no operation succeeded");
    }
    return cnt;
  }


  static void makeCheckLists(List<Operation> _todo) {
    int _nonConflictCnt = 0;
    int _conflictCnt = 0;
    int _independentCnt = 0;
    int _conflictClusterCnt = 0;
    for (int i = _todo.size() - 1; i >= 0; i--) {
      Operation op = _todo.get(i);
      for (int j = _todo.size() - 1; j >= 0; j--) {
        if (i == j) { continue; }
        Operation op2 = _todo.get(j);
        if (!(op.isInConflictWithNothing() || op2.isInConflictWithNothing()) &&
            (op.isInConflict(op2) || op2.isInConflict(op))) {
          if (op.conflictList.size() == 0) {
            if (op2.conflictCluster > 0) {
              op.conflictCluster = op2.conflictCluster;
            } else {
              op.conflictCluster = ++_conflictClusterCnt;
            }
          }
          op.addConflictOperation(op2);
          _conflictCnt++;
        } else {
        }
      }
      if (op.conflictList.size() == 0) {
        _independentCnt++;
      }
    }
    if (DEBUG) {
      System.err.println("conflictClusterCnt=" + _conflictClusterCnt + ", independentCnt=" + _independentCnt + ", nonConflictCnt=" + _nonConflictCnt + ", conflictCnt=" + _conflictCnt);
    }
  }

  abstract static class Operation {

    int conflictCluster;
    List<Operation> conflictList = Collections.emptyList();
    List<Operation> nonConflictList = Collections.emptyList();
    boolean[] check;
    int[] enter;
    boolean[] result;
    boolean mutation;

    public void addConflictOperation(Operation op) {
      if (conflictList.size() == 0) {
        conflictList = new ArrayList<>();
      }
      conflictList.add(op);
    }

    public void addNonConflictOperation(Operation op) {
      if (nonConflictList.size() == 0) {
        nonConflictList = new ArrayList<>();
      }
      nonConflictList.add(op);
    }

    public boolean checkComplete(int _threadIndex, Cache c) {
      return checkComplete(_threadIndex, c, 0);
    }

    final String spaces(int cnt) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < cnt; i++) {
        sb.append(' ');
      }
      return sb.toString();
    }

    protected boolean checkComplete(int _threadIndex, Cache c, int _indent) {
      if (enter[_threadIndex] == 2) {
        return result[_threadIndex];
      }
      if (enter[_threadIndex] == 1) {
        return true;
      }
      enter[_threadIndex] = 1;
      if (isMutation()) {
        if (check[_threadIndex]) {
          if (CHECK_DEBUG)  System.err.println(spaces(_indent) + "+ " + this);
          if (conflictList.size() > 0) {
            for (Operation o : conflictList) {
              if (o.isMutation() && o.check[_threadIndex]) {
                fail(this + " implies not: " + o);
              }
            }
            if (CHECK_DEBUG) System.err.println(spaces(_indent) + "  " + conflictList.size() + " conflicts false");
          }
          if (nonConflictList.size() > 0) {
            int _nonConflictOkayCnt = 0;
            for (Operation o : nonConflictList) {
              if (o.checkComplete(_threadIndex, c, _indent + 1)) {
                _nonConflictOkayCnt++;
              }
            }
            if (_nonConflictOkayCnt > 0) {
              if (CHECK_DEBUG) err.println(spaces(_indent) + "  " + _nonConflictOkayCnt + " non conflicts true");
              result[_threadIndex] = true;
              enter[_threadIndex] = 2;
              return true;
            }
            fail(this + ": expecting one success on the non conflict list");
          }
          result[_threadIndex] = true;
          enter[_threadIndex] = 2;
          return true;
        } else if (conflictList.size() == 0) {
          fail(this + " is expected to succeed");
        }
      }
      result[_threadIndex] = false;
      enter[_threadIndex] = 2;
      return false;
    }

    /**
     * The operation did mutate the cache
     */
    public boolean isMutation() { return mutation; }

    public abstract boolean check(Cache c);

    public abstract void perform(Cache c);

    public abstract boolean isInConflict(Operation op);

    public boolean noParallelOperations() { return false; }

    public boolean isInConflictWithNothing() { return false; }

    public boolean isCheckAlwaysTrue() { return false; }

  }

  static class Put extends Operation {

    Object key;
    Object value;

    Put(Object key, Object value) {
      this.key = key;
      this.value = value;
      mutation = true;
    }

    @Override
    public boolean check(Cache c) {
      Object obj = c.peek(key);
      if (value == obj) {
        return true;
      }
      return value.equals(obj);
    }

    @Override
    public void perform(Cache c) {
      c.put(key, value);
    }

    @Override
    public boolean isInConflict(Operation op) {
      if (op instanceof Put) {
        Put put = (Put) op;
        return
          (key.equals((put.key)) &&
          !(value == put.value || value.equals(put.value)));
      }
      return false;
    }

    @Override
    public String toString() {
      return "Put{" +
          "key=" + key +
          ", value=" + value +
          '}';
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) {
        return true;
      }
      if (o == null || getClass() != o.getClass()) {
        return false;
      }
      Put put = (Put) o;
      if (!key.equals(put.key)) {
        return false;
      }
      return Objects.equals(value, put.value);
    }

    @Override
    public int hashCode() {
      int result = key.hashCode();
      result = 31 * result + (value != null ? value.hashCode() : 0);
      return result;
    }
  }

  static class Peek extends Operation {

    Object key;

    Peek(Object key) {
      this.key = key;
    }

    @Override
    public boolean check(Cache c) {
      return true;
    }

    @Override
    public void perform(Cache c) {
      c.peek(key);
    }

    @Override
    public boolean isInConflict(Operation op) {
      return false;
    }

    @Override
    public boolean isInConflictWithNothing() {
      return true;
    }

    @Override
    public boolean isCheckAlwaysTrue() {
      return true;
    }

    @Override
    public String toString() {
      return "Peek{" +
          "key=" + key +
          '}';
    }

    @Override
    public int hashCode() {
      return -4711;
    }

    @Override
    public boolean equals(Object obj) {
      return obj instanceof Peek;
    }

  }

  static class Remove extends Operation {

    Object key;

    Remove(Object key) {
      this.key = key;
    }

    @Override
    public boolean check(Cache c) {
      return c.peekEntry(key) == null;
    }

    @Override
    public void perform(Cache c) {
      mutation = c.containsAndRemove(key);
    }

    @Override
    public boolean isInConflict(Operation op) {
      if (op instanceof Put) {
        return key.equals(((Put) op).key);
      }
      if (op instanceof GetIdent) {
        return key.equals(((GetIdent) op).key);
      }
      return false;
    }

    @Override
    public String toString() {
      return "Remove{" +
          "key=" + key +
          '}';
    }

    @Override
    public int hashCode() {
      return -4711;
    }

    @Override
    public boolean equals(Object obj) {
      return obj instanceof Peek;
    }

  }


  /**
   * A get that may fetch a value from the source. The source is supposed
   * to return the same value as the key.
   */
  static class GetIdent extends Operation {

    Object key;

    GetIdent(Object key) {
      this.key = key;
    }

    @Override
    public boolean check(Cache c) {
      if (!mutation) {
        return true;
      }
      boolean f = key.equals(c.peek(key));
      return f;
    }

    @Override
    public void perform(Cache c) {
      Object obj = c.get(key);
      if (obj.equals(key)) {
        mutation = true;
      }
    }

    @Override
    public boolean isInConflict(Operation op) {
      if (op instanceof Put) {
        return
            (key.equals(((Put) op).key)) &&
            !(key.equals(((Put) op).value));
      }
      return false;
    }

    @Override
    public String toString() {
      return "GetIdent{" +
          "key=" + key +
          '}';
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) {
        return true;
      }
      if (o == null || getClass() != o.getClass()) {
        return false;
      }
      GetIdent get = (GetIdent) o;
      return key.equals(get.key);
    }

    @Override
    public int hashCode() {
      return key.hashCode();
    }

  }

  static class Clear extends Operation {

    {
      mutation = true;
    }

    @Override
    public boolean check(Cache c) {
      return !c.entries().iterator().hasNext();
    }

    @Override
    public void perform(Cache c) {
      if (DEBUG) {
        System.err.println("clear");
      }
      c.clear();
    }

    @Override
    public boolean isInConflict(Operation op) {
      if (op instanceof Clear) {
        return false;
      }
      return !(op instanceof Remove);
    }

    @Override
    public String toString() {
      return "Clear";
    }

    @Override
    public int hashCode() {
      return -4711;
    }

    @Override
    public boolean equals(Object obj) {
      return obj instanceof Clear;
    }

  }

  static class Purge extends Operation {

    @Override
    public boolean check(Cache c) {
      return true;
    }

    @Override
    public void perform(Cache c) {
      // c.purge();
    }

    @Override
    public boolean isInConflict(Operation op) {
      return false;
    }

    @Override
    public String toString() {
      return "Purge";
    }

    @Override
    public int hashCode() {
      return -4712;
    }

    @Override
    public boolean equals(Object obj) {
      return obj instanceof Purge;
    }

  }

}
