// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compares the JMH results of two versions, written by {@code run-regression.sh} as
 * {@code result-<version>-<round>.json} with the versions {@code base} and {@code new}.
 *
 * <p>Secondary metrics, e.g. the counters of a benchmark or the results of a profiler, get a
 * row of their own, the metric name after the benchmark name. For a metric whose name ends with
 * {@code .max}, e.g. of {@link HeapProfiler}, a fork's sample is the maximum of its iterations.
 *
 * <p>The mean of each fork is one sample. For each benchmark and parameter combination it prints
 * both means, the difference in percent and its 95% confidence interval (Welch's t-test). A
 * {@code *} marks a difference whose interval does not contain zero. With few forks the interval
 * is wide; a difference below a few percent is not reliable on a notebook.
 *
 * <p>Usage: {@code java -cp target/classes org.cache2k.regression.CompareResults <directory>}
 */
public final class CompareResults {

  private CompareResults() { }

  public static void main(String[] args) throws IOException {
    if (args.length != 1) {
      System.err.println("Usage: CompareResults <directory with result-<version>-<round>.json>");
      System.exit(2);
    }
    Map<String, Map<String, List<Double>>> samples = new TreeMap<>();
    try (DirectoryStream<Path> files =
           Files.newDirectoryStream(Paths.get(args[0]), "result-*-*.json")) {
      for (Path file : files) {
        String name = file.getFileName().toString();
        String version = name.substring("result-".length(), name.lastIndexOf('-'));
        String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        if (json.trim().isEmpty()) {
          continue;
        }
        for (Object o : (List<?>) new Json(json).parse()) {
          addSamples(samples, version, (Map<?, ?>) o);
        }
      }
    }
    System.out.println("| benchmark | parameters | base | new | diff | 95% interval | forks |");
    System.out.println("|---|---|---:|---:|---:|---|---|");
    for (Map.Entry<String, Map<String, List<Double>>> e : samples.entrySet()) {
      List<Double> base = e.getValue().get("base");
      List<Double> next = e.getValue().get("new");
      if (base == null || next == null || base.size() < 2 || next.size() < 2) {
        continue;
      }
      System.out.println(row(e.getKey(), base, next));
    }
  }

  private static void addSamples(Map<String, Map<String, List<Double>>> samples,
                                 String version, Map<?, ?> result) {
    String benchmark = (String) result.get("benchmark");
    String name = benchmark.substring(benchmark.lastIndexOf('.', benchmark.lastIndexOf('.') - 1) + 1);
    String parameters = "";
    Map<?, ?> params = (Map<?, ?>) result.get("params");
    if (params != null) {
      StringBuilder sb = new StringBuilder();
      for (Map.Entry<?, ?> p : new TreeMap<>(params).entrySet()) {
        sb.append(sb.length() == 0 ? "" : " ").append(p.getKey()).append('=').append(p.getValue());
      }
      parameters = sb.toString();
    }
    addMetric(samples, version, name + " | " + parameters, (Map<?, ?>) result.get("primaryMetric"));
    Map<?, ?> secondary = (Map<?, ?>) result.get("secondaryMetrics");
    if (secondary != null) {
      for (Map.Entry<?, ?> m : secondary.entrySet()) {
        addMetric(samples, version, name + ":" + m.getKey() + " | " + parameters,
          (Map<?, ?>) m.getValue());
      }
    }
  }

  private static void addMetric(Map<String, Map<String, List<Double>>> samples,
                                String version, String key, Map<?, ?> metric) {
    Object rawData = metric.get("rawData");
    if (!(rawData instanceof List)) {
      return;
    }
    boolean max = key.substring(0, key.indexOf(" | ")).endsWith(".max");
    List<Double> list = samples.computeIfAbsent(key, k -> new LinkedHashMap<>())
      .computeIfAbsent(version, k -> new ArrayList<>());
    for (Object fork : (List<?>) rawData) {
      double sum = 0;
      double maximum = Double.NEGATIVE_INFINITY;
      List<?> iterations = (List<?>) fork;
      for (Object v : iterations) {
        double d = ((Number) v).doubleValue();
        sum += d;
        maximum = Math.max(maximum, d);
      }
      list.add(max ? maximum : sum / iterations.size());
    }
  }

  private static String row(String key, List<Double> base, List<Double> next) {
    double mb = mean(base);
    double mn = mean(next);
    double vb = variance(base, mb) / base.size();
    double vn = variance(next, mn) / next.size();
    double se = Math.sqrt(vb + vn);
    double df = vb + vn == 0 ? 1 :
      (vb + vn) * (vb + vn)
        / (vb * vb / (base.size() - 1) + vn * vn / (next.size() - 1));
    double d = mn - mb;
    double h = tQuantile(df) * se;
    return String.format(Locale.ROOT, "| %s | %.3f | %.3f | %+.1f%% | [%+.1f, %+.1f]%s | %d/%d |",
      key, mb, mn, 100 * d / mb, 100 * (d - h) / mb, 100 * (d + h) / mb,
      Math.abs(d) > h ? " *" : "", base.size(), next.size());
  }

  private static double mean(List<Double> values) {
    double sum = 0;
    for (double v : values) {
      sum += v;
    }
    return sum / values.size();
  }

  private static double variance(List<Double> values, double mean) {
    double sum = 0;
    for (double v : values) {
      sum += (v - mean) * (v - mean);
    }
    return sum / (values.size() - 1);
  }

  /** Two sided 95% quantile of the t distribution, rounded up to the next table entry. */
  static double tQuantile(double df) {
    double[][] table = {
      {1, 12.71}, {2, 4.30}, {3, 3.18}, {4, 2.78}, {5, 2.57}, {6, 2.45}, {7, 2.36}, {8, 2.31},
      {9, 2.26}, {10, 2.23}, {12, 2.18}, {15, 2.13}, {20, 2.09}, {30, 2.04}, {60, 2.00}};
    for (double[] entry : table) {
      if (df <= entry[0]) {
        return entry[1];
      }
    }
    return 1.96;
  }

  /** Minimal JSON parser, enough for the result files of JMH. */
  static final class Json {

    private final String s;
    private int pos;

    Json(String s) {
      this.s = s;
    }

    Object parse() {
      skipSpace();
      char c = s.charAt(pos);
      switch (c) {
        case '{': return parseObject();
        case '[': return parseArray();
        case '"': return parseString();
        default: return parseLiteral();
      }
    }

    private Map<String, Object> parseObject() {
      Map<String, Object> map = new LinkedHashMap<>();
      pos++;
      skipSpace();
      if (s.charAt(pos) == '}') {
        pos++;
        return map;
      }
      for (;;) {
        skipSpace();
        String key = parseString();
        skipSpace();
        expect(':');
        map.put(key, parse());
        skipSpace();
        if (s.charAt(pos++) == '}') {
          return map;
        }
      }
    }

    private List<Object> parseArray() {
      List<Object> list = new ArrayList<>();
      pos++;
      skipSpace();
      if (s.charAt(pos) == ']') {
        pos++;
        return list;
      }
      for (;;) {
        list.add(parse());
        skipSpace();
        if (s.charAt(pos++) == ']') {
          return list;
        }
      }
    }

    private String parseString() {
      expect('"');
      StringBuilder sb = new StringBuilder();
      for (;;) {
        char c = s.charAt(pos++);
        if (c == '"') {
          return sb.toString();
        }
        if (c == '\\') {
          char e = s.charAt(pos++);
          switch (e) {
            case 'n': sb.append('\n'); break;
            case 't': sb.append('\t'); break;
            case 'r': sb.append('\r'); break;
            case 'b': sb.append('\b'); break;
            case 'f': sb.append('\f'); break;
            case 'u':
              sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
              pos += 4;
              break;
            default: sb.append(e);
          }
        } else {
          sb.append(c);
        }
      }
    }

    private Object parseLiteral() {
      int start = pos;
      while (pos < s.length() && ",]} \t\r\n".indexOf(s.charAt(pos)) < 0) {
        pos++;
      }
      String token = s.substring(start, pos);
      switch (token) {
        case "true": return Boolean.TRUE;
        case "false": return Boolean.FALSE;
        case "null": return null;
        case "NaN": return Double.NaN;
        default: return Double.parseDouble(token);
      }
    }

    private void expect(char c) {
      if (s.charAt(pos) != c) {
        throw new IllegalArgumentException("Expected '" + c + "' at position " + pos);
      }
      pos++;
    }

    private void skipSpace() {
      while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) {
        pos++;
      }
    }

  }

}
