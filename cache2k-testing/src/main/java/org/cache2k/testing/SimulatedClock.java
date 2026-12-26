// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testing;

import org.cache2k.operation.Scheduler;
import org.cache2k.operation.TimeReference;
import org.cache2k.testing.category.TimingTests;

import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Simulated clock implementation that moves fast when {@link #sleep} is called and
 * is delivering timer events whenever a scheduled time is passed.
 *
 * <p>In case the testing target is starting parallel tasks via an executor, those
 * need to be wrapped via {@link #wrapExecutor(Executor)}. If an execution is pending
 * the call to {@link #sleep} will not advance time but wait for the executions.
 *
 * @author Jens Wilke
 */
public class SimulatedClock extends TimeReference.Milliseconds implements Scheduler {

  static final ThreadLocal<Boolean> EXECUTOR_CONTEXT = ThreadLocal.withInitial(() -> false);

  /**
   * Current time of the clock in ticks.
   */
  final AtomicLong now;

  /**
   * Use a fair lock implementation to ensure that there is no bias towards
   * the progress thread.
   */
  private final ReentrantLock structureLock = new ReentrantLock();

  /**
   * The tree sorts the timer events.
   * Guarded by: {@link #structureLock}.
   */
  private final TreeMap<Event, Event> tree = new TreeMap<>();

  /**
   * Every time we look on the clock we count this.
   */
  private final AtomicLong clockReadingCounter = new AtomicLong();

  /**
   * Clock makes a millisecond progress after this many readings.
   */
  private static final int CLOCK_READING_PROGRESS = 1000;

  /**
   * If an executor is wrapped, the number of tasks that are waiting or executing.
   */
  private int tasksWaitingForExecution = 0;

  /**
   * Lock and wait object, if we want to wait until all parallel tasks are executed.
   */
  private final Object parallelExecutionsWaiter = new Object();

  /**
   * Scheduled jobs are executed some millis after the scheduled time was reached.
   * That is to simulate that time passes during execution and that it is not possible
   * to exactly execute at a point in time. Randomized by default.
   */
  private final int jobExecutionLagTicks;

  /**
   * Executor used to move the clock. If ticks() moves the clock, we need
   * to do that in a separate executor, because that may trigger timer events.
   * Otherwise, that can mean a deadlock since ticks() is called within
   * the cache when a lock is held.
   */
  private final Executor advanceExecutor = wrapExecutor(ForkJoinPool.commonPool());

  /**
   * Count timer events. Guarded by lock.
   */
  private int eventSequenceCount;

  private final boolean deterministic;

  /**
   * Create a clock with the initial time.
   *
   * @param initialTicks initial time in millis since epoch, can start 0 for easy debugging
   */
  public SimulatedClock(boolean deterministic, long initialTicks) {
    now = new AtomicLong(initialTicks);
    this.deterministic = deterministic;
    if (deterministic) {
      jobExecutionLagTicks = 0;
    } else {
      jobExecutionLagTicks = (int) (System.currentTimeMillis() % 2);
    }
  }

  public SimulatedClock(long initialTicks) {
    this(false, initialTicks);
  }

  public SimulatedClock() {
    this(1000000);
  }

  public void schedule(Runnable runnable, long delayMillis) {
    long ticks = rawTicks() + toTicks(Duration.ofMillis(delayMillis));
    boolean overflow = ticks < 0;
    if (overflow) {
      schedule(runnable, Long.MAX_VALUE, Long.MAX_VALUE);
      return;
    }
    schedule(runnable, ticks, ticks + jobExecutionLagTicks);
  }

  private void schedule(Runnable runnable, long requestedMillis, long millis) {
    structureLock.lock();
    try {
      Event event = new Event(eventSequenceCount++, requestedMillis, millis, runnable);
      tree.put(event, event);
    } finally {
      structureLock.unlock();
    }
  }

  @Override
  public void execute(Runnable command) {
    schedule(command, 0, 0);
  }

  final Runnable advance = () -> progressAndRunEvents(rawTicks() + 1);

  /**
   * Returns the current simulated time. Schedules a clock progress by one tick if
   * this was called {@value CLOCK_READING_PROGRESS} times.
   */
  @Override
  public long ticks() {
    if (!deterministic && clockReadingCounter.incrementAndGet() % CLOCK_READING_PROGRESS == 0) {
      advanceExecutor.execute(advance);
    }
    return rawTicks();
  }

  long rawTicks() {
    return now.get();
  }

  /**
   * A sleep of {@code 0} waits an undefined amount of time, possibly running scheduled tasks.
   * A value greater then {@code 0}s advances the time just by the specified amount.
   */
  @Override
  public void sleep(long ticks) throws InterruptedException {
    if (EXECUTOR_CONTEXT.get()) {
      sleepInExecutor(ticks);
      return;
    }
    if (ticks < 0) {
      settle();
      return;
    }
    if (ticks == 0) {
      sleep0();
      return;
    }
    // ticks() might trigger a clock advance, adding some random here
    long wakeupTime = ticks() + ticks;
    assert wakeupTime > 0;
    progressAndRunEvents(wakeupTime);
  }

  /**
   * Wait for all tasks to execute. Right now there is no absolute timeout, so this will
   * block if some tasks are still pending.
   */
  public void settle() throws InterruptedException {
    for (;;) {
      synchronized (parallelExecutionsWaiter) {
        if (tasksWaitingForExecution > 0) {
          parallelExecutionsWaiter.wait();
        } else {
          return;
        }
      }
    }
  }

  /**
   * When run from within an executor, don't make time progress.
   * We wait until another thread (the testing thread) moves time forward.
   * This is not heavily used. Tests we sleep in executors should be
   * examined and may be replaced.
   */
  private void sleepInExecutor(long ticks) throws InterruptedException {
    CountDownLatch latch = new CountDownLatch(1);
    schedule(latch::countDown, ticksToMillisCeiling(ticks - rawTicks()));
    // continue event without being notified, this is
    // for the case if the test waits on a semaphore
    //noinspection ResultOfMethodCallIgnored
    latch.await(3, TimeUnit.MILLISECONDS);
  }

  /**
   * Sleep(0) means sleep until something happens, so we
   * wait for tasks to be executed or the next timer event.
   *
   * <p>While tasks are executing, this waits a little and returns without moving the time, also
   * if tasks are still running, so the caller checks the state while the operation is in
   * progress. Waiting until all tasks are done would test only the end state.
   */
  private void sleep0() throws InterruptedException {
    if (getTasksWaitingForExecutionCount() > 0) {
      // not a busy loop: wait until all tasks are done, at most a few millis
      waitForTaskExecutionOnce();
      return;
    }
    Event e = nextEvent();
    long now = rawTicks();
    if (e == null) {
      // nothing will happen anymore. sleep faster.
      moveForward(now + 1);
      return;
    }
    if (e.time <= now) {
      runEvent(e);
      return;
    }
    // move forward to the next event, or in 1 tick increments if event is lagging
    putBack(e);
    if (e.requestedWakeupTime - 1 <= now) {
      moveForward(now + 1);
      return;
    }
    moveForward(e.requestedWakeupTime - 1);
  }

  /**
   * For sleep0: This waits a bit if there is parallel execution going on.
   * We want to avoid busy wait, because of test execution time, however, we don't want to
   * wait until the execution is finished to do proper testing.
   */
  private void waitForTaskExecutionOnce() throws InterruptedException {
    synchronized (parallelExecutionsWaiter) {
      if (tasksWaitingForExecution > 0) {
        // allow cycling, although the task is not finished yet to possibly see intermediate state
        parallelExecutionsWaiter.wait(5);
      }
    }
  }

  public Executor wrapExecutor(Executor ex) {
    return new WrappedExecutor(ex);
  }

  /**
   * Clear any upcoming tasks and wait for executing tasks to finish because
   * any outstanding task may schedule tasks again.
   */
  public void reset() {
    while (true) {
      structureLock.lock();
      try {
        tree.clear();
        if (getTasksWaitingForExecutionCount() == 0) {
          break;
        }
      } finally {
        structureLock.unlock();
      }
      try {
        waitForTaskExecutionOnce();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }

  private Event nextEvent() {
    Map.Entry<Event, Event> e;
    structureLock.lock();
    try {
      e = tree.pollFirstEntry();
      if (e != null) {
        return e.getKey();
      }
    } finally {
      structureLock.unlock();
    }
    return null;
  }

  private void putBack(Event e) {
    structureLock.lock();
    try {
      tree.put(e, e);
    } finally {
      structureLock.unlock();
    }
  }

  /**
   * Move clock forward and notify waiting events while doing so.
   *
   * @param time time until events should be notified, inclusive.
   *             -1 to execute no events and return next scheduled time
   */
  private void progressAndRunEvents(long time) {
    while (true) {
      Event u;
      Map.Entry<Event, Event> e;
      structureLock.lock();
      try {
        e = tree.pollFirstEntry();
        if (e != null) {
          u = e.getKey();
          if (u.time > time) {
            tree.put(u, u);
            break;
          }
        } else {
          break;
        }
      } finally {
        structureLock.unlock();
      }
      moveForward(u.time);
      runEvent(u);
      // loop until all events are executed up to that time
      // this is for sleep(delta > 0), where the test does not want to
      // see things going on within that delta
    }
    moveForward(time);
    return;
  }

  /**
   * Execute in calling thread always, which give semi deterministic behavior
   * there might be additional started tasks on other executors
   */
  private void runEvent(Event e) {
    e.action.run();
  }

  /**
   * Test code can simulate concurrent clock movements
   */
  protected void injectConcurrentAdvancing() { }

  /**
   * Update clock to the given time. Make sure to move the clock only forward and
   * update only if not moved forward by somebody else. This is called
   * with a time in the future, if nothing will happen in between.
   */
  void moveForward(long time) {
    long currentTime = rawTicks();
    injectConcurrentAdvancing();
    while (currentTime < time) {
      if (now.compareAndSet(currentTime, time)) {
        break;
      }
      currentTime = rawTicks();
      injectConcurrentAdvancing();
    }
  }

  public String toString() {
    structureLock.lock();
    try {
      return "clock#" + Integer.toString(hashCode(), 36) +
        "{time=" + now + ", tasksWaitingForExecution=" +
        getTasksWaitingForExecutionCount() + ", events=" + tree + "}";
    } finally {
      structureLock.unlock();
    }
  }

  static class Event implements Comparable<Event> {

    final int number;
    /** The actual time requested by the timer */
    final long requestedWakeupTime;
    /** The time when we will execute, may lag a bit */
    final long time;
    final Runnable action;

    Event(int sequenceNumber, long requestedWakeupTime, long time, Runnable action) {
      if (time < requestedWakeupTime) {
        throw new IllegalArgumentException("execution time must be after or equal requested time, execution time=" + time + ", requested time=" + requestedWakeupTime);
      }
      this.number = sequenceNumber;
      this.time = time;
      this.requestedWakeupTime = requestedWakeupTime;
      this.action = action;
    }

    @Override
    public int compareTo(Event o) {
      if (time < o.time) {
        return -1;
      }
      if (time > o.time) {
        return 1;
      }
      // we can have events at the same time, differ unique sequence number
      return o.number - number;
    }

    public String toString() {
      return "Event#" + number + "{" +
        "requestedWakeupTime=" + timeToString(requestedWakeupTime) +
        ", time=" + timeToString(time) + "}";
    }
  }

  static String timeToString(long time) {
    return time == Long.MAX_VALUE ? "eternal" : Long.toString(time);
  }

  private void taskAboutToBeScheduled() {
    synchronized (parallelExecutionsWaiter) {
      tasksWaitingForExecution++;
    }

  }

  private void taskFinished() {
    synchronized (parallelExecutionsWaiter) {
      tasksWaitingForExecution--;
      if (tasksWaitingForExecution == 0) {
        parallelExecutionsWaiter.notifyAll();
      }
    }
  }

  public int getTasksWaitingForExecutionCount() {
    synchronized (parallelExecutionsWaiter) {
      return tasksWaitingForExecution;
    }
  }

  class WrappedExecutor implements Executor {

    private final Executor executor;

    WrappedExecutor(Executor ex) {
      executor = ex;
    }

    @Override
    public void execute(Runnable r) {
      taskAboutToBeScheduled();
      try {
        executor.execute(() -> {
          // restore, the executor may run the task in the calling thread, e.g. the test thread
          boolean previous = EXECUTOR_CONTEXT.get();
          EXECUTOR_CONTEXT.set(true);
          try {
            r.run();
          } finally {
            EXECUTOR_CONTEXT.set(previous);
            taskFinished();
          }
        });
      } catch (RejectedExecutionException ex) {
        taskFinished();
        throw new RejectedExecutionException(ex);
      }
    }

    @Override
    public String toString() {
      return "WrappedExecutor{clock=" + Integer.toString(SimulatedClock.this.hashCode(), 36)
        + ", executor=" + executor + '}';
    }
  }

}
