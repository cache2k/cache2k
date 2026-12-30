// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.expiry;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.testing.SimulatedClock;
import org.cache2k.testing.category.TimingTests;
import org.cache2k.testsuite.eviction.Trace;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * Compares refresh ahead strategies by replaying a time stamped access trace. No assertions,
 * the output are markdown tables to evaluate the trade-off between hits, loads,
 * request latency and the age of the served values.
 *
 * <p>Two strategies are modeled:
 * <ul>
 *   <li>Timer, the cache2k approach: after a load, the refresh is scheduled at a point in time
 *   before or at the expiry. At that time the refresh is done if the entry was accessed
 *   at least {@code minAccess} times since the load. The threshold may differ after a load
 *   triggered by a request and after a refresh, see
 *   {@link RefreshAheadPolicy#minimumAccessCount}. The request that triggered the load does
 *   not count. While a refresh is running, the previous value is served, also when
 *   it expired in the meantime.</li>
 *   <li>Access, the Caffeine approach ({@code refreshAfterWrite}): the first access after the
 *   refresh time returns the current value and starts the refresh. When the value expired
 *   while the refresh is running, the request waits for it.</li>
 * </ul>
 *
 * <p>A load takes a time drawn from a {@link DoubleSupplier} (0 by default). A request that
 * finds no value starts a load and waits for it, a request that finds a load running waits
 * for the rest of it. Both are misses, but only the first one is a load. The expiry and refresh
 * times are counted from the end of a load, which is the time of the served value.
 *
 * @author Jens Wilke
 */
@Category(TimingTests.class)
public class RefreshAheadPlaybackIT {

  static final int TTL = 3 * 60;
  static final double INF = Double.POSITIVE_INFINITY;

  enum Strategy { NONE, TIMER, ACCESS }

  /**
   * One run of a trace.
   */
  interface Simulation {
    /** @return true on a hit, then {@link #latency()} and {@link #age()} are for this request */
    boolean access(int now, int key);
    /** Do the timer work up to now, remove expired entries and return the size */
    int size(int now);
    long loads();
    long refreshes();
    /** Latency of the last request in seconds */
    double latency();
    /** Age of the value served by the last request in seconds */
    double age();
  }

  static class Entry {
    boolean hasValue;
    double valueTime;
    double expiryTime = INF;
    double refreshTime = INF;
    int accessCount;
    int minAccess;
    double loadDone = Double.NaN;
    boolean loadIsRefresh;

    boolean loading() {
      return !Double.isNaN(loadDone);
    }
  }

  static class Model implements Simulation {

    final Map<Integer, Entry> map = new HashMap<>();
    final Strategy strategy;
    final int ttl;
    final int refreshOffset;
    final int minAccessAfterLoad;
    final int minAccessAfterRefresh;
    final DoubleSupplier loadTime;
    long loads;
    long refreshes;
    double latency;
    double age;

    /**
     * @param ttl expiry time after a load in seconds, {@code Integer.MAX_VALUE} for no expiry
     * @param refreshOffset time after a load when the refresh happens (timer) or can be
     *                      triggered (access)
     * @param minAccessAfterLoad timer strategy: accesses needed after a load triggered
     *                           by a request, not counting that request
     * @param minAccessAfterRefresh timer strategy: accesses needed after a refresh
     */
    Model(Strategy strategy, int ttl, int refreshOffset,
          int minAccessAfterLoad, int minAccessAfterRefresh, DoubleSupplier loadTime) {
      this.strategy = strategy;
      this.ttl = ttl;
      this.refreshOffset = refreshOffset;
      this.minAccessAfterLoad = minAccessAfterLoad;
      this.minAccessAfterRefresh = minAccessAfterRefresh;
      this.loadTime = loadTime;
    }

    @Override
    public boolean access(int now, int key) {
      Entry e = map.computeIfAbsent(key, k -> new Entry());
      advance(e, now);
      boolean staleWhileRefresh =
        strategy == Strategy.TIMER && e.loading() && e.loadIsRefresh;
      if (e.hasValue && (now < e.expiryTime || staleWhileRefresh)) {
        latency = 0;
        age = now - e.valueTime;
        e.accessCount++;
        if (strategy == Strategy.ACCESS && !e.loading() && now >= e.refreshTime) {
          startLoad(e, now, true);
          advance(e, now);
        }
        return true;
      }
      age = 0;
      if (e.loading()) {
        latency = e.loadDone - now;
        e.accessCount++;
        return false;
      }
      latency = startLoad(e, now, false);
      advance(e, now);
      return false;
    }

    /**
     * Process the timer events of the entry up to now: the end of a load and the
     * start of a timer refresh.
     */
    void advance(Entry e, double now) {
      while (true) {
        if (e.loading()) {
          if (e.loadDone > now) {
            return;
          }
          completeLoad(e);
          continue;
        }
        if (strategy == Strategy.TIMER && e.refreshTime <= now) {
          double t = e.refreshTime;
          e.refreshTime = INF;
          if (e.accessCount >= e.minAccess) {
            startLoad(e, t, true);
          }
          continue;
        }
        return;
      }
    }

    double startLoad(Entry e, double start, boolean refresh) {
      double duration = loadTime.getAsDouble();
      e.loadDone = start + duration;
      e.loadIsRefresh = refresh;
      e.refreshTime = INF;
      loads++;
      if (refresh) {
        refreshes++;
      }
      return duration;
    }

    void completeLoad(Entry e) {
      double t = e.loadDone;
      e.loadDone = Double.NaN;
      e.hasValue = true;
      e.valueTime = t;
      e.expiryTime = ttl == Integer.MAX_VALUE ? INF : t + ttl;
      e.refreshTime = strategy == Strategy.NONE ? INF : t + refreshOffset;
      e.minAccess = e.loadIsRefresh ? minAccessAfterRefresh : minAccessAfterLoad;
      e.accessCount = 0;
    }

    @Override
    public int size(int now) {
      Iterator<Entry> it = map.values().iterator();
      while (it.hasNext()) {
        Entry e = it.next();
        advance(e, now);
        if (!e.loading() && now >= e.expiryTime) {
          it.remove();
        }
      }
      return map.size();
    }

    @Override public long loads() { return loads; }
    @Override public long refreshes() { return refreshes; }
    @Override public double latency() { return latency; }
    @Override public double age() { return age; }
  }

  /**
   * The real cache2k with a {@link SimulatedClock}, a synchronous executor and a refresh ahead
   * policy with the same parameters as the timer {@link Model}. Loads take no time,
   * latency and age are not measured (NaN).
   * The refresh runs in the timer event, at the refresh time.
   */
  static class Cache2kSimulation implements Simulation {

    static final long START_OFFSET_MILLIS = 1000;
    final SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    final Cache<Integer, Integer> cache;
    long loads;
    long refreshes;

    Cache2kSimulation(int ttl, int refreshOffset, int minAccessAfterLoad,
                      int minAccessAfterRefresh) {
      Executor executor = clock.wrapExecutor(Runnable::run);
      long aheadMillis = (ttl - refreshOffset) * 1000L;
      RefreshAheadPolicy<Integer, Integer, Object> policy =
        new RefreshAheadPolicy<Integer, Integer, Object>() {
          @Override
          public long refreshAheadTime(RefreshContext<Integer, Integer, Object> ctx) {
            return ctx.getExpiryTime() - aheadMillis;
          }

          @Override
          public int minimumAccessCount(RefreshContext<Integer, Integer, Object> ctx,
                                        long refreshTime) {
            return ctx.isRefreshAhead() ? minAccessAfterRefresh : minAccessAfterLoad;
          }
        };
      cache = Cache2kBuilder.of(Integer.class, Integer.class)
        .timeReference(clock)
        .scheduler(clock)
        .executor(executor)
        .loaderExecutor(executor)
        .refreshExecutor(executor)
        .expireAfterWrite(ttl, TimeUnit.SECONDS)
        .refreshAheadPolicy(policy)
        .loader(k -> {
          loads++;
          return k;
        })
        .build();
    }

    @Override
    public boolean access(int now, int key) {
      advanceClock(now);
      long loadsBefore = loads;
      cache.get(key);
      return loads == loadsBefore;
    }

    private void advanceClock(int time) {
      long move = time * 1000L + START_OFFSET_MILLIS - clock.ticks();
      if (move > 0) {
        long loadsBefore = loads;
        try {
          clock.sleep(move);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new RuntimeException("interrupted");
        }
        refreshes += loads - loadsBefore;
      }
    }

    @Override
    public int size(int now) {
      advanceClock(now);
      return cache.asMap().size();
    }

    void close() {
      cache.close();
    }

    @Override public long loads() { return loads; }
    @Override public long refreshes() { return refreshes; }
    @Override public double latency() { return Double.NaN; }
    @Override public double age() { return Double.NaN; }
  }

  static class Result {
    final String label;
    long hits;
    long requests;
    long loads;
    long refreshes;
    long accumulatedSize;
    int maxSize;
    double[] latency;
    double[] age;

    Result(String label, int requestCount) {
      this.label = label;
      latency = new double[requestCount];
      age = new double[requestCount];
    }

    void record(boolean hit, int size, double latency, double age) {
      if (hit) {
        hits++;
      }
      this.latency[(int) requests] = latency;
      this.age[(int) requests] = age;
      requests++;
      accumulatedSize += size;
      maxSize = Math.max(maxSize, size);
    }

    void sort() {
      Arrays.sort(latency);
      Arrays.sort(age);
    }

    double hitRate() {
      return hits * 100D / requests;
    }

    static double mean(double[] a) {
      double sum = 0;
      for (double v : a) {
        sum += v;
      }
      return sum / a.length;
    }

    /** Values must be sorted */
    static double percentile(double[] a, double p) {
      int idx = (int) Math.ceil(p / 100 * a.length) - 1;
      return a[Math.max(0, Math.min(a.length - 1, idx))];
    }
  }

  static Result playback(String label, Simulation sim, int[] trace) {
    Result res = new Result(label, trace.length / 2);
    for (int i = 0; i < trace.length; i += 2) {
      int now = trace[i];
      boolean hit = sim.access(now, trace[i + 1]);
      res.record(hit, sim.size(now), sim.latency(), sim.age());
    }
    res.loads = sim.loads();
    res.refreshes = sim.refreshes();
    res.sort();
    return res;
  }

  static DoubleSupplier fixed(double seconds) {
    return () -> seconds;
  }

  /**
   * Load time with a log-normal distribution, seeded so runs can be repeated.
   * A sigma of 1 means p90 is 3.6 times the median and p99 is 10 times the median.
   */
  static DoubleSupplier logNormal(double median, double sigma, long seed) {
    Random random = new Random(seed);
    return () -> median * Math.exp(sigma * random.nextGaussian());
  }

  static Model expiryOnly(int ttl, DoubleSupplier loadTime) {
    return new Model(Strategy.NONE, ttl, 0, 0, 0, loadTime);
  }

  static Model timer(int ttl, int refreshPercent, int minAfterLoad, int minAfterRefresh,
                     DoubleSupplier loadTime) {
    return new Model(Strategy.TIMER, ttl, ttl * refreshPercent / 100,
      minAfterLoad, minAfterRefresh, loadTime);
  }

  static Model access(int ttl, int refreshOffset, DoubleSupplier loadTime) {
    return new Model(Strategy.ACCESS, ttl, refreshOffset, 0, 0, loadTime);
  }

  /** Timer configurations: min accesses after load and after refresh */
  static final int[][] MIN_ACCESS = {{0, 1}, {1, 1}, {1, 2}, {2, 3}};

  static String timerLabel(int[] min, int refreshPercent) {
    String name = min[0] == 0 && min[1] == 1 ? " (LEGACY_DEFAULT)"
      : min[0] == 1 && min[1] == 1 ? " (DEFAULT)" : "";
    return "timer " + min[0] + "/" + min[1] + name + " @" + refreshPercent + "%";
  }

  /**
   * Prints results as markdown table. Δhits and Δloads are relative to the baseline,
   * "used" is Δhits / refreshes, the share of refreshes that turned a miss into a hit.
   */
  static class Table {

    final String title;
    final Result baseline;
    final boolean latency;
    final List<Result> rows = new ArrayList<>();

    Table(String title, Result baseline, boolean latency) {
      this.title = title;
      this.baseline = baseline;
      this.latency = latency;
      rows.add(baseline);
    }

    Table add(Result r) {
      rows.add(r);
      return this;
    }

    void print() {
      StringBuilder sb = new StringBuilder();
      sb.append("\n### ").append(title).append(", baseline: ").append(baseline.label)
        .append("\n\n");
      sb.append("| config | hit % | hits | loads | Δhits | Δloads | refreshes | used % "
        + "| avg size | max size |");
      if (latency) {
        sb.append(" latency mean | p50 | p90 | p99 | waits % |");
      }
      sb.append(" age mean | age p99 | age max |\n");
      sb.append("|---|--:|--:|--:|--:|--:|--:|--:|--:|--:|");
      if (latency) {
        sb.append("--:|--:|--:|--:|--:|");
      }
      sb.append("--:|--:|--:|\n");
      for (Result r : rows) {
        long dHits = r.hits - baseline.hits;
        long dLoads = r.loads - baseline.loads;
        sb.append("| ").append(r.label)
          .append(" | ").append(String.format("%.2f", r.hitRate()))
          .append(" | ").append(r.hits)
          .append(" | ").append(r.loads)
          .append(" | ").append(dHits)
          .append(" | ").append(dLoads)
          .append(" | ").append(r.refreshes)
          .append(" | ").append(r.refreshes == 0 ? "-"
            : String.format("%.0f", dHits * 100D / r.refreshes))
          .append(" | ").append(r.accumulatedSize / r.requests)
          .append(" | ").append(r.maxSize)
          .append(" | ");
        if (latency) {
          long waits = Arrays.stream(r.latency).filter(v -> v > 0).count();
          sb.append(String.format("%.3f | %.2f | %.2f | %.2f | %.2f | ",
            Result.mean(r.latency), Result.percentile(r.latency, 50),
            Result.percentile(r.latency, 90), Result.percentile(r.latency, 99),
            waits * 100D / r.requests));
        }
        if (Double.isNaN(Result.mean(r.age))) {
          sb.append("- | - | - |\n");
        } else {
          sb.append(String.format("%.1f | %.0f | %.0f |\n",
            Result.mean(r.age), Result.percentile(r.age, 99), r.age[r.age.length - 1]));
        }
      }
      System.err.print(sb);
    }
  }

  static int[] trace() {
    return Trace.WEBLOG424_NOROBOTS.get();
  }

  /**
   * Same maximum staleness for all: TTL 180s, loads take no time.
   */
  @Test
  public void compareAtSameTtl() {
    int[] trace = trace();
    Table t = new Table("TTL " + TTL + "s, load time 0",
      playback("expiry only", expiryOnly(TTL, fixed(0)), trace), false);
    t.add(playback("no expiry", expiryOnly(Integer.MAX_VALUE, fixed(0)), trace));
    for (int[] min : MIN_ACCESS) {
      for (int p : new int[]{50, 75, 90, 95, 99, 100}) {
        t.add(playback(timerLabel(min, p), timer(TTL, p, min[0], min[1], fixed(0)), trace));
      }
    }
    for (int p = 20; p <= 95; p += 15) {
      t.add(playback("access @" + p + "%", access(TTL, TTL * p / 100, fixed(0)), trace));
    }
    t.print();
  }

  /**
   * Allow values twice as old as the TTL. Baseline is the plain expiry with the longer
   * TTL, to see what the refresh adds on top of it.
   */
  @Test
  public void doubleTtl() {
    int[] trace = trace();
    int ttl = TTL * 2;
    Table t = new Table("max staleness " + ttl + "s, load time 0",
      playback("expiry only " + ttl + "s", expiryOnly(ttl, fixed(0)), trace), false);
    t.add(playback("expiry only " + TTL + "s", expiryOnly(TTL, fixed(0)), trace));
    t.add(playback("access ttl " + ttl + "s, refresh after " + TTL + "s",
      access(ttl, TTL, fixed(0)), trace));
    for (int[] min : MIN_ACCESS) {
      t.add(playback("ttl " + ttl + "s, " + timerLabel(min, 50),
        timer(ttl, 50, min[0], min[1], fixed(0)), trace));
      t.add(playback("ttl " + ttl + "s, " + timerLabel(min, 100),
        timer(ttl, 100, min[0], min[1], fixed(0)), trace));
    }
    t.print();
  }

  /**
   * Do the findings at TTL 180s hold for other TTLs and with the robot traffic?
   */
  @Test
  public void ttlAndTraceSweep() {
    String[] traceNames = {"weblog-424 no robots", "weblog-424 with robots"};
    Trace[] traces = {Trace.WEBLOG424_NOROBOTS, Trace.WEBLOG424_ROBOTS};
    for (int ti = 0; ti < traces.length; ti++) {
      int[] trace = traces[ti].get();
      for (int ttl : new int[]{60, 600, 3600}) {
        Table t = new Table(traceNames[ti] + ", TTL " + ttl + "s, load time 0",
          playback("expiry only", expiryOnly(ttl, fixed(0)), trace), false);
        for (int[] min : MIN_ACCESS) {
          t.add(playback(timerLabel(min, 100), timer(ttl, 100, min[0], min[1], fixed(0)),
            trace));
        }
        t.add(playback(timerLabel(MIN_ACCESS[1], 50), timer(ttl, 50, 1, 1, fixed(0)), trace));
        for (int p : new int[]{20, 50, 80}) {
          t.add(playback("access @" + p + "%", access(ttl, ttl * p / 100, fixed(0)), trace));
        }
        t.print();
      }
    }
  }

  /**
   * With a load time, refreshing at the expiry time is no longer free: the value is
   * outdated while the refresh runs. Which refresh time is best, and what does the refresh
   * do to the request latency?
   */
  @Test
  public void loadTime() {
    int[] trace = trace();
    String[] names = {"load 1s", "load 5s", "load 20s", "load lognormal median 1s sigma 1"};
    for (int i = 0; i < names.length; i++) {
      final int variant = i;
      Supplier<DoubleSupplier> lt = () -> {
        switch (variant) {
          case 0: return fixed(1);
          case 1: return fixed(5);
          case 2: return fixed(20);
          default: return logNormal(1, 1, 4711);
        }
      };
      Table t = new Table("TTL " + TTL + "s, " + names[i],
        playback("expiry only", expiryOnly(TTL, lt.get()), trace), true);
      for (int[] min : new int[][]{MIN_ACCESS[1], MIN_ACCESS[2]}) {
        for (int p : new int[]{80, 90, 95, 99, 100}) {
          t.add(playback(timerLabel(min, p), timer(TTL, p, min[0], min[1], lt.get()), trace));
        }
      }
      for (int p : new int[]{50, 70, 90}) {
        t.add(playback("access @" + p + "%", access(TTL, TTL * p / 100, lt.get()), trace));
      }
      t.print();
    }
  }

  /**
   * Check the timer model against the real cache2k. Loads take no time. Differences come from
   * the timer lag of cache2k, which runs the refresh up to a second after the refresh time.
   */
  @Test
  public void modelVersusCache2k() {
    int[] trace = trace();
    Table t = new Table("model versus cache2k, TTL " + TTL + "s",
      playback("model expiry only", expiryOnly(TTL, fixed(0)), trace), false);
    int[][] configs = {{0, 1, 100}, {1, 1, 100}, {1, 1, 90}, {1, 2, 99}, {2, 3, 50}};
    for (int[] c : configs) {
      int[] min = {c[0], c[1]};
      t.add(playback("model " + timerLabel(min, c[2]),
        timer(TTL, c[2], c[0], c[1], fixed(0)), trace));
      Cache2kSimulation sim = new Cache2kSimulation(TTL, TTL * c[2] / 100, c[0], c[1]);
      t.add(playback("cache2k " + timerLabel(min, c[2]), sim, trace));
      sim.close();
    }
    t.print();
  }

}
