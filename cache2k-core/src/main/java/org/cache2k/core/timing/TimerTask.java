// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core.timing;

/**
 * Task for the simple timer
 *
 * @author Jens Wilke
 */
public abstract class TimerTask implements Runnable {

  private static final long UNSCHEDULED = -1;
  long time = UNSCHEDULED;
  TimerTask next, prev = null;
  void insert(TimerTask t) { t.next = next; t.prev = this; next.prev = t; next = t; }
  void remove() { prev.next = next; next.prev = prev; next = prev = null; }
  void execute() { prev = this; }
  void markForImmediateExecution() {
    time = 0; next = null; prev = this;
  }
  boolean isOccupied() { return next != this; }

  static class Sentinel extends TimerTask {
    { next = prev = this; }
    @Override protected void action() { }
  }

  /**
   * The action to be performed by this timer task.
   */
  protected abstract void action();

  /**
   * Not thread save to use directly, use {@link Timer#cancel(TimerTask)}
   * It can happen that cancel is called on a task that is already
   * executing
   *
   * @return true, if really cancelled, to do resource cleanup in subclasses
   */
  protected boolean cancel() {
    if (next != null) {
      remove();
      return true;
    }
    return false;
  }

  /**
   * For the special case of immediate execution this implements
   * {@code Runnable}.
   */
  @Override
  public void run() {
    assert isExecuted();
    action();
  }

  public boolean isUnscheduled() {
    return time == UNSCHEDULED;
  }

  public boolean isExecuted() {
    return next == null && prev == this;
  }

  public boolean isCancelled() {
    return prev == null;
  }

  public boolean isScheduled() {
    return time != UNSCHEDULED && !isCancelled();
  }

  public String getState() {
    if (isUnscheduled()) {
      return "unscheduled";
    }
    if (isCancelled()) {
      return "cancelled";
    }
    if (isExecuted()) {
      return "executed";
    }
    return "scheduled";
  }

  @Override
  public String toString() {
    return this.getClass().getSimpleName() + "{" +
      "hash=" + Integer.toString(System.identityHashCode(this), 36) +
      ", state=" + getState() +
      ", time=" + time +
      '}';
  }

}
