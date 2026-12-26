// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.pinpoint.clock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Delayed;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RunnableFuture;
import java.util.concurrent.RunnableScheduledFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A {@link ScheduledExecutorService} on a {@link PinpointClock} and {@link PinpointScheduler},
 * for code under test that takes a scheduled executor. With a {@link SimulatedClock} it runs in
 * simulated time.
 *
 * <p>Tasks are given to the scheduler; with the simulated clock they are events that run in the
 * thread that moves the clock, not in pool threads, when the time reaches them. Delays and
 * periods are in the ticks of the clock, milliseconds. Blocking calls
 * ({@link java.util.concurrent.Future#get()}, {@link #awaitTermination}, {@link #invokeAll},
 * {@link #invokeAny}) call {@code sleep(0)} of the clock until they are done, so the simulated
 * clock moves; otherwise a call from the test thread would wait forever. A timeout of a blocking
 * call is measured in the time of the clock.
 *
 * @author Jens Wilke
 */
public class PinpointScheduledExecutor extends AbstractExecutorService
  implements ScheduledExecutorService {

  /** The same object as {@link #scheduler}: the scheduler runs its tasks in this time */
  private final PinpointClock clock;
  private final PinpointScheduler scheduler;
  /** Submitted and not done, for shutdown */
  private final Set<ScheduledFutureTask<?>> pending = ConcurrentHashMap.newKeySet();
  private volatile boolean shutdown;

  /**
   * One object for time and scheduling, e.g. a {@link SimulatedClock}: the tasks the scheduler
   * runs must run in the time of the clock, and its {@code sleep(0)} must let them run.
   */
  public <C extends PinpointClock & PinpointScheduler> PinpointScheduledExecutor(C clock) {
    this.clock = clock;
    this.scheduler = clock;
  }

  /**
   * Runs the command at the next move of the clock. A future of {@link #submit} or
   * {@link #invokeAll} is scheduled as it is.
   */
  @Override
  public void execute(Runnable command) {
    if (command instanceof ScheduledFutureTask) {
      submitAt((ScheduledFutureTask<?>) command);
      return;
    }
    schedule(command, 0, TimeUnit.MILLISECONDS);
  }

  @Override
  protected <T> RunnableFuture<T> newTaskFor(Runnable runnable, T value) {
    return new ScheduledFutureTask<>(Executors.callable(runnable, value), now(), 0);
  }

  @Override
  protected <T> RunnableFuture<T> newTaskFor(Callable<T> callable) {
    return new ScheduledFutureTask<>(callable, now(), 0);
  }

  @Override
  public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
    return submitAt(
      new ScheduledFutureTask<>(Executors.callable(command), now() + toTicks(delay, unit), 0));
  }

  @Override
  public <V> ScheduledFuture<V> schedule(Callable<V> callable, long delay, TimeUnit unit) {
    return submitAt(new ScheduledFutureTask<>(callable, now() + toTicks(delay, unit), 0));
  }

  @Override
  public ScheduledFuture<?> scheduleAtFixedRate(Runnable command, long initialDelay,
                                                long period, TimeUnit unit) {
    if (period <= 0) {
      throw new IllegalArgumentException("period must be positive");
    }
    return submitAt(new ScheduledFutureTask<>(Executors.callable(command),
      now() + toTicks(initialDelay, unit), toTicks(period, unit)));
  }

  @Override
  public ScheduledFuture<?> scheduleWithFixedDelay(Runnable command, long initialDelay,
                                                   long delay, TimeUnit unit) {
    if (delay <= 0) {
      throw new IllegalArgumentException("delay must be positive");
    }
    return submitAt(new ScheduledFutureTask<>(Executors.callable(command),
      now() + toTicks(initialDelay, unit), -toTicks(delay, unit)));
  }

  private <V> ScheduledFutureTask<V> submitAt(ScheduledFutureTask<V> f) {
    if (shutdown) {
      throw new RejectedExecutionException("shut down");
    }
    pending.add(f);
    scheduler.schedule(f, Math.max(0, f.time - now()));
    return f;
  }

  /**
   * Run one of the tasks, cancel the others. The clock moves until one is done without an
   * exception or all failed.
   */
  @Override
  public <T> T invokeAny(Collection<? extends Callable<T>> tasks)
    throws InterruptedException, ExecutionException {
    try {
      return invokeAny(tasks, Long.MAX_VALUE, TimeUnit.MILLISECONDS);
    } catch (TimeoutException ex) {
      throw new ExecutionException(ex);
    }
  }

  @Override
  public <T> T invokeAny(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit)
    throws InterruptedException, ExecutionException, TimeoutException {
    if (tasks.isEmpty()) {
      throw new IllegalArgumentException("no tasks");
    }
    long deadline = deadline(timeout, unit);
    List<ScheduledFutureTask<T>> futures = new ArrayList<>();
    for (Callable<T> task : tasks) {
      ScheduledFutureTask<T> f = new ScheduledFutureTask<>(task, now(), 0);
      futures.add(f);
      submitAt(f);
    }
    try {
      ExecutionException lastFailure = null;
      for (;;) {
        boolean allDone = true;
        for (ScheduledFutureTask<T> f : futures) {
          if (!f.isDone()) {
            allDone = false;
            continue;
          }
          try {
            return f.get();
          } catch (ExecutionException ex) {
            lastFailure = ex;
          }
        }
        if (allDone) {
          throw lastFailure;
        }
        if (now() >= deadline) {
          throw new TimeoutException();
        }
        clock.sleep(0);
      }
    } finally {
      for (ScheduledFutureTask<T> f : futures) {
        f.cancel(true);
      }
    }
  }

  @Override
  public void shutdown() {
    shutdown = true;
  }

  /**
   * Cancels the tasks that did not run yet and returns them. A running task in the clock's
   * thread is not interrupted.
   */
  @Override
  public List<Runnable> shutdownNow() {
    shutdown = true;
    List<Runnable> notRun = new ArrayList<>();
    for (ScheduledFutureTask<?> f : pending) {
      if (f.cancel(false)) {
        notRun.add(f);
      }
    }
    return notRun;
  }

  @Override
  public boolean isShutdown() {
    return shutdown;
  }

  @Override
  public boolean isTerminated() {
    return shutdown && pending.isEmpty();
  }

  @Override
  public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
    long deadline = deadline(timeout, unit);
    while (!isTerminated()) {
      if (now() >= deadline) {
        return false;
      }
      clock.sleep(0);
    }
    return true;
  }

  private long now() {
    return clock.ticks();
  }

  private static long toTicks(long duration, TimeUnit unit) {
    return unit.toMillis(duration);
  }

  private long deadline(long timeout, TimeUnit unit) {
    long ticks = toTicks(timeout, unit);
    long deadline = now() + ticks;
    return deadline < 0 ? Long.MAX_VALUE : deadline;
  }

  /**
   * A task given to the scheduler. Periodic, if {@code period} is not 0: positive for a fixed
   * rate, from the time it was due, negative for a fixed delay, from the end of the run.
   */
  private class ScheduledFutureTask<V> extends FutureTask<V>
    implements RunnableScheduledFuture<V> {

    /** Due time in ticks of the clock */
    private volatile long time;
    private final long period;

    ScheduledFutureTask(Callable<V> callable, long time, long period) {
      super(callable);
      this.time = time;
      this.period = period;
    }

    @Override
    public boolean isPeriodic() {
      return period != 0;
    }

    @Override
    public long getDelay(TimeUnit unit) {
      return unit.convert(time - now(), TimeUnit.MILLISECONDS);
    }

    @Override
    public int compareTo(Delayed o) {
      return Long.compare(getDelay(TimeUnit.MILLISECONDS), o.getDelay(TimeUnit.MILLISECONDS));
    }

    @Override
    public void run() {
      if (!isPeriodic()) {
        super.run();
        return;
      }
      // periodic tasks stop at shutdown, as in ScheduledThreadPoolExecutor
      if (shutdown) {
        cancel(false);
        return;
      }
      if (!runAndReset()) {
        pending.remove(this);
        return;
      }
      time = period > 0 ? time + period : now() - period;
      scheduler.schedule(this, Math.max(0, time - now()));
    }

    @Override
    protected void done() {
      pending.remove(this);
    }

    /** Moves the clock until the task is done */
    @Override
    public V get() throws InterruptedException, ExecutionException {
      while (!isDone()) {
        clock.sleep(0);
      }
      return super.get();
    }

    /** Moves the clock until the task is done or the timeout in simulated time passed */
    @Override
    public V get(long timeout, TimeUnit unit)
      throws InterruptedException, ExecutionException, TimeoutException {
      long deadline = deadline(timeout, unit);
      while (!isDone()) {
        if (now() >= deadline) {
          throw new TimeoutException();
        }
        clock.sleep(0);
      }
      return super.get();
    }
  }

}
