// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.testsuite.eviction;

import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.event.CacheEntryEvictedListener;
import org.cache2k.operation.TimeReference;
import org.cache2k.testing.SimulatedClock;
import org.junit.AfterClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.TimeUnit;
import java.util.function.ToLongFunction;

import static java.util.Locale.ROOT;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compare idle scanning to the established time to idle semantics on a recorded trace, see
 * {@code doc/design/idle-scan.md}. Asserts the properties the comparison stands for, the exact
 * numbers are checked by {@link IdleScanPlaybackIT}. The markdown tables go to
 * {@code target/playback-results/TimeTracePlaybackTest.md}, nothing to the console.
 *
 * @author Jens Wilke
 * @see <a href="https://github.com/cache2k/cache2k/issues/39">Github issue #39 - Time to Idle</a>
 */
public class TimeTracePlaybackTest {

  static final int SCAN_MINUTES_FROM = 40;
  static final int SCAN_MINUTES_TO = 50;
  static final int TTI_MINUTES_FROM = 55;
  static final int TTI_MINUTES_TO = 65;
  /** Number of increases of the time setting over which a value has to grow */
  static final int GROWTH_WINDOW = 3;
  /** Minimum advantage in hit rate over time to idle at the same average size */
  static final double MIN_HIT_RATE_ADVANTAGE = 0.5;

  private static final Map<String, String> SECTIONS = new ConcurrentSkipListMap<>();

  @AfterClass
  public static void writeTables() throws IOException {
    Path dir = Paths.get(System.getProperty("project.build.directory", "target"),
      "playback-results");
    Files.createDirectories(dir);
    StringBuilder sb = new StringBuilder();
    sb.append("# Playback of Trace.WEBLOG424_NOROBOTS\n");
    for (String section : SECTIONS.values()) {
      sb.append("\n").append(section);
    }
    Files.write(dir.resolve(TimeTracePlaybackTest.class.getSimpleName() + ".md"),
      sb.toString().getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Request count, unique keys and maximum hit rate of the trace, as given in issue #39.
   */
  @Test
  public void traceStatistics() {
    PlaybackResult res = playback(new LruCache(), Trace.WEBLOG424_NOROBOTS.get());
    SECTIONS.put("0", "## Trace statistics\n\n" + res + "\n");
    assertThat(res.requestCount).isEqualTo(66319);
    assertThat(res.requestCount - res.hitCount).as("unique keys").isEqualTo(8810);
    assertThat(res.getHitrate()).isEqualTo("86.72");
  }

  /**
   * At the same average cache size the idle scan has more hits than exact time to idle. The
   * time to idle hit rate at the average size of each idle scan run is interpolated from the
   * time to idle runs.
   */
  @Test
  public void idleScanBeatsTimeToIdleAtSameSize() {
    int[] trace = Trace.WEBLOG424_NOROBOTS.get();
    List<PlaybackResult> tti = new ArrayList<>();
    StringBuilder sb = new StringBuilder("## Established time to idle semantics\n\n");
    sb.append(tableHeader("Time to idle/Minutes"));
    for (int i = TTI_MINUTES_FROM; i <= TTI_MINUTES_TO; i++) {
      PlaybackResult res = playback(new LruCache(i * 60), trace);
      tti.add(res);
      sb.append(markdownRow(i, res));
    }
    List<PlaybackResult> scan = new ArrayList<>();
    sb.append("\n## Time to idle emulation via idle scan\n\n");
    sb.append(tableHeader("Idle scan time/Minutes"));
    for (int i = SCAN_MINUTES_FROM; i <= SCAN_MINUTES_TO; i++) {
      PlaybackResult res = runWithCache2k(Long.MAX_VALUE, i * 60, trace);
      scan.add(res);
      sb.append(markdownRow(i, res));
    }
    SECTIONS.put("1", sb.toString());
    assertGrowing("time to idle", tti);
    assertGrowing("idle scan", scan);
    int compared = 0;
    for (PlaybackResult res : scan) {
      double size = res.getAverageSize();
      if (size < tti.get(0).getAverageSize() || size > tti.get(tti.size() - 1).getAverageSize()) {
        continue;
      }
      compared++;
      assertThat(res.getHitRatePercent())
        .as("hit rate of idle scan at average size " + res.getAverageSize())
        .isGreaterThan(interpolateHitRate(tti, size) + MIN_HIT_RATE_ADVANTAGE);
    }
    assertThat(compared).as("idle scan runs within the sizes of time to idle").isGreaterThan(3);
  }

  /**
   * Idle scan combined with the capacity eviction: the size stays within the capacity, a longer
   * scan time gives more hits.
   */
  @Test
  public void idleScanWithCapacity() {
    int[] trace = Trace.WEBLOG424_NOROBOTS.get();
    StringBuilder sb = new StringBuilder();
    for (int capacity : new int[]{1000, 2000}) {
      sb.append("## Idle scan with a capacity of ").append(capacity).append(" entries\n\n");
      sb.append(tableHeader("Idle scan time/Minutes"));
      List<PlaybackResult> results = new ArrayList<>();
      for (int i = SCAN_MINUTES_FROM; i <= SCAN_MINUTES_TO; i++) {
        PlaybackResult res = runWithCache2k(capacity, i * 60, trace);
        results.add(res);
        sb.append(markdownRow(i, res));
        assertThat(res.maxSize).isLessThanOrEqualTo(capacity);
      }
      sb.append("\n");
      SECTIONS.put("2", sb.toString());
      assertGrowsOnAverage("hits with capacity " + capacity, results, r -> r.hitCount);
    }
  }

  /**
   * Time from the last access to the eviction, the histogram of issue #39. No entry is evicted
   * less than one idle scan time after its last access.
   */
  @Test
  public void idleTimeUntilEviction() {
    int[] trace = Trace.WEBLOG424_NOROBOTS.get();
    int minutes = 45;
    PlaybackResult res = runWithCache2k(true, Long.MAX_VALUE, minutes * 60, trace);
    StringBuilder sb = new StringBuilder("## Idle time until eviction\n\n");
    sb.append(tableHeader("Idle scan time/Minutes"));
    sb.append(markdownRow(minutes, res));
    sb.append("\n");
    res.histogram.print(sb);
    SECTIONS.put("3", sb.toString());
    assertThat(res.histogram.minIdleMillis)
      .as("minimum time from last access to eviction")
      .isGreaterThanOrEqualTo(minutes * 60 * 1000L);
  }

  static String tableHeader(String firstColumn) {
    return "| " + firstColumn + " | Maximum cache size | Average cache size | Hitrate |\n" +
      "|---:|---:|---:|---:|\n";
  }

  static String markdownRow(int i, PlaybackResult res) {
    return "| " + i + " | " + res.maxSize + " | " + res.getAverageSize() + " | " +
      res.getHitrate() + " |\n";
  }

  /** Average size and hits grow with the time setting */
  static void assertGrowing(String label, List<PlaybackResult> results) {
    assertGrowsOnAverage("average size of " + label, results, PlaybackResult::getAverageSize);
    assertGrowsOnAverage("hits of " + label, results, r -> r.hitCount);
  }

  /**
   * The value grows with the time setting on average over {@value #GROWTH_WINDOW} increases.
   * A single increase may give less, how the scans align with the requests varies, so each
   * value is compared with the one {@value #GROWTH_WINDOW} settings before.
   */
  static void assertGrowsOnAverage(String label, List<PlaybackResult> results,
                                   ToLongFunction<PlaybackResult> value) {
    for (int i = GROWTH_WINDOW; i < results.size(); i++) {
      assertThat(value.applyAsLong(results.get(i)))
        .as(label + ", setting " + i + " against " + (i - GROWTH_WINDOW) + " of the sweep")
        .isGreaterThan(value.applyAsLong(results.get(i - GROWTH_WINDOW)));
    }
  }

  /** Hit rate at the average size, linear between the two neighbouring results */
  static double interpolateHitRate(List<PlaybackResult> sortedBySize, double size) {
    for (int i = 1; i < sortedBySize.size(); i++) {
      PlaybackResult lo = sortedBySize.get(i - 1);
      PlaybackResult hi = sortedBySize.get(i);
      if (size <= hi.getAverageSize()) {
        double span = hi.getAverageSize() - lo.getAverageSize();
        double f = span == 0 ? 0 : (size - lo.getAverageSize()) / span;
        return lo.getHitRatePercent() + f * (hi.getHitRatePercent() - lo.getHitRatePercent());
      }
    }
    throw new IllegalArgumentException("size out of range: " + size);
  }

  public static PlaybackResult playback(CacheSimulation cache, int[] trace) {
    assert trace.length > 0;
    PlaybackResult result = new PlaybackResult();
    for (int i = 0; i < trace.length; i += 2) {
      int time = trace[i];
      int key = trace[i+1];
      boolean hit = cache.access(time, key);
      result.record(hit, cache.getSize());
    }
    return result;
  }

  static String extractColdSizeHotSize(Cache c) {
    String s = c.toString();
    int idx = s.indexOf("coldSize=");
    int idx2 = s.indexOf(", hotMax", idx);
    return s.substring(idx, idx2);
  }

  public static PlaybackResult runWithCache2k(long entryCapacity, long scanTimeSeconds, int[] trace) {
    return runWithCache2k(false, entryCapacity, scanTimeSeconds, trace);
  }

  public static PlaybackResult runWithCache2k(boolean histogram, long entryCapacity, long scanTimeSeconds, int[] trace) {
    SimulatedClock clock = new SimulatedClock(true, START_OFFSET_MILLIS);
    DurationHistogram histo = histogram ? new DurationHistogram(clock) : null;
    Cache2kBuilder<Integer, Data> builder = Cache2kBuilder.of(Integer.class, Data.class)
      .timeReference(clock)
      .scheduler(clock)
      .executor(clock.wrapExecutor(Runnable::run))
      .idleScanTime(scanTimeSeconds, TimeUnit.SECONDS)
      .entryCapacity(entryCapacity)
      .strictEviction(true);
    if (histo != null) {
      builder.addListener((CacheEntryEvictedListener<Integer, Data>) (x, entry)
        -> histo.recordEviction(entry.getValue()));
    }
    Cache<Integer, Data> cache = builder.build();
    PlaybackResult res = playback(new Cache2kCache(clock, cache), trace);
    res.histogram = histo;
    cache.close();
    return res;
  }

  static class DurationHistogram {
    static final long UNIT = 1000 * 60;
    static final long RESOLUTION = 5;
    final TreeMap<Long, List<Data>> map = new TreeMap<>();
    final TimeReference clock;
    long minIdleMillis = Long.MAX_VALUE;
    long maxIdleMillis = 0;
    public DurationHistogram(TimeReference clock) {
      this.clock = clock;
    }
    public void recordEviction(Data d) {
      long idleMillis = clock.ticks() - seconds2millis(d.lastAccess);
      minIdleMillis = Math.min(minIdleMillis, idleMillis);
      maxIdleMillis = Math.max(maxIdleMillis, idleMillis);
      long delta = idleMillis / UNIT;
      delta -= delta % RESOLUTION;
      List<Data> l = map.computeIfAbsent(delta, k -> new ArrayList<>());
      l.add(d);
    }
    /** Markdown table, idle time in minutes, a bucket per {@value #RESOLUTION} minutes */
    public void print(StringBuilder sb) {
      sb.append("| Idle time until eviction | Count | Count as Bar |\n|---:|---:|:---|\n");
      int maxSize = 0;
      for (List<Data> l : map.values()) {
        maxSize = Math.max(maxSize, l.size());
      }
      for (Map.Entry<Long, List<Data>> e : map.entrySet()) {
        sb.append("| ").append(e.getKey()).append(" | ").append(e.getValue().size()).append(" | ")
          .append(bar(maxSize, e.getValue().size())).append(" |\n");
      }
      sb.append("\nMinimum: ").append(minIdleMillis / 1000).append(" s, maximum: ")
        .append(maxIdleMillis / 1000).append(" s\n");
    }
  }

  static String bar(int max, int size) {
    final String bar =
      "::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::::";
    return bar.substring(0, size * (bar.length()) / max);
  }

  public static class PlaybackResult {
    long hitCount;
    long accumulatedSize;
    long requestCount;
    long refreshCount;
    int maxSize = 0;
    DurationHistogram histogram;

    public void record(boolean hit, int size) {
      requestCount++;
      if (hit) { hitCount++; }
      accumulatedSize += size;
      maxSize = Math.max(maxSize, size);
    }

    public double getHitRatePercent() {
      return hitCount * 100D / requestCount;
    }

    public String getHitrate() {
      return String.format(ROOT, "%.2f", getHitRatePercent());
    }

    public long getAverageSize() {
      return accumulatedSize / requestCount;
    }

    public long getRefreshCount() {
      return refreshCount;
    }

    public void setRefreshCount(long refreshCount) {
      this.refreshCount = refreshCount;
    }

    @Override
    public String toString() {
      return "PlaybackResult{" +
        "hitCount=" + hitCount +
        ", averageSize=" + (accumulatedSize / requestCount) +
        ", maxSize=" + maxSize +
        ", requestCount=" + requestCount +
        ", hitrate=" + getHitrate() +
        ", refreshCount=" + refreshCount +
        ", loadCount=" + (refreshCount + requestCount - hitCount) +
        '}';
    }
  }

  public interface CacheSimulation {
    /**
     * @param now time in seconds
     */
    boolean access(int now, int key);
    int getSize();
    default long getRefreshCount() { return 0; }
  }

  static class Data {
    int key;
    Data prev, next = this;
    int lastAccess;
    private void remove() {
      next.prev = prev;
      prev.next = next;
      next = prev = null;
    }
    private void insert(Data head) {
      prev = head;
      next = head.next;
      next.prev = this;
      head.next = this;
    }
    @Override
    public String toString() {
      return lastAccess + "," + key;
    }
  }

  static final long START_OFFSET_MILLIS = 1000;

  static class Cache2kCache implements CacheSimulation {

    private final SimulatedClock clock;
    private final Cache<Integer, Data> cache;
    private final int lastNow = -1;

    public Cache2kCache(SimulatedClock clock, Cache<Integer, Data> cache) {
      this.clock = clock;
      this.cache = cache;
    }

    @Override
    public boolean access(int time, int key) {
      long now = seconds2millis(time);
      advanceClock(now);
      Data d = cache.get(key);
      boolean hit = true;
      if (d == null) {
        d = new Data();
        d.key = key;
        cache.put(key, d);
        hit = false;
      }
      d.lastAccess = time;
      return hit;
    }

    private void advanceClock(long now) {
      if (now != lastNow) {
        long moveClock = now - clock.ticks();
        if (moveClock > 0) {
          try {
            clock.sleep(moveClock);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("interrupted");
          }
        }
      }
    }

    @Override
    public int getSize() {
      return cache.asMap().size();
    }

    @Override
    public String toString() {
      return extractColdSizeHotSize(cache);
    }

  }

  private static long seconds2millis(int time) {
    return time * 1000 + START_OFFSET_MILLIS;
  }

  /**
   * Use LRU list for time to idle.
   */
  static class LruCache implements CacheSimulation {

    private final int timeToIdle;
    private final Data lru = new Data();
    private final Map<Integer, Data> map = new HashMap<>();

    /** Default constructor, do not apply time to idle */
    public LruCache() {
      this(Integer.MAX_VALUE / 2);
    }

    public LruCache(int timeToIdle) {
      this.timeToIdle = timeToIdle;
    }

    @Override
    public boolean access(int now, int key) {
      Data d = map.get(key);
      boolean hit;
      if (hit = d != null) {
        d.remove();
      } else {
        d = new Data();
        d.key = key;
        map.put(key, d);
      }
      d.lastAccess = now;
      d.insert(lru);
      expireIdle(now);
      return hit;
    }

    private void expireIdle(int now) {
      while (lru.prev != lru && lru.prev.lastAccess <= (now - timeToIdle)) {
        map.remove(lru.prev.key);
        lru.prev.remove();
      }
    }

    @Override
    public int getSize() {
      return map.size();
    }

  }

}
