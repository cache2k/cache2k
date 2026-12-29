// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Removes source lines that match a pattern, by default {@code assert} statements, from the
 * aggregated JaCoCo XML report, writes the cleaned report as XML and CSV and checks the
 * coverage floor on it.
 *
 * <p>An assert has a branch that never runs, the one for disabled assertions, and its failing
 * condition is never true in a passing build. So every assert lowers the ratio of covered
 * branches, although it adds checks. JaCoCo can exclude classes only, not lines, hence this
 * program. The counters of a removed line are subtracted from its source file and all
 * enclosing elements (package, group, report). The counters of classes and methods are not
 * changed: the report does not tell which method a line belongs to (the start line of a
 * constructor may be the line of a field initializer). So the cleaned CSV has a row per source
 * file instead of per class, its sums are the totals of the report. Complexity and method
 * counters are not changed. The HTML report cannot be cleaned, JaCoCo builds it from the
 * execution data.
 *
 * <p>A matching line and its continuation lines up to the line that ends with {@code ;} are
 * removed. Run with the JDK, no compilation needed:
 *
 * <pre>
 * java CleanCoverage.java --xml jacoco.xml --out DIR --sources ROOT [--exclude REGEX]
 *   [--floor-lines RATIO] [--floor-branches RATIO]
 * </pre>
 *
 * <p>The source of a file in the group (module) {@code m} is searched in
 * {@code ROOT/m/src/main/java}, then in all {@code ROOT/}*{@code /src/main/java}; the same for
 * {@code src/main/java11}, sources compiled for Java 11 into the same output.
 * Exits with 1 if a ratio is below its floor.
 */
public class CleanCoverage {

  static final String DEFAULT_EXCLUDE = "^\\s*assert\\b";
  static final String[] CSV_COUNTERS = {"INSTRUCTION", "BRANCH", "LINE", "COMPLEXITY", "METHOD"};

  public static void main(String[] args) throws Exception {
    Map<String, String> opt = parseArgs(args);
    Path xml = Paths.get(require(opt, "xml"));
    Path out = Paths.get(require(opt, "out"));
    Path sources = Paths.get(require(opt, "sources"));
    Pattern exclude = Pattern.compile(opt.getOrDefault("exclude", DEFAULT_EXCLUDE));
    Document doc = parse(xml);
    Element report = doc.getDocumentElement();
    long[] plainLines = counter(report, "LINE");
    long[] plainBranches = counter(report, "BRANCH");
    CleanCoverage cleaner = new CleanCoverage(sources, exclude);
    cleaner.clean(report);
    cleaner.checkConsistency(report);
    Files.createDirectories(out);
    write(doc, out.resolve("jacoco.xml"));
    writeCsv(report, out.resolve("jacoco.csv"));
    long[] lines = counter(report, "LINE");
    long[] branches = counter(report, "BRANCH");
    System.out.printf(Locale.ROOT,
      "Coverage without %d excluded lines (%s): lines %s, branches %s%n",
      cleaner.removedLines, exclude.pattern(), ratio(lines), ratio(branches));
    System.out.printf(Locale.ROOT, "Plain JaCoCo coverage: lines %s, branches %s%n",
      ratio(plainLines), ratio(plainBranches));
    boolean ok = checkFloor("lines", lines, opt.get("floor-lines")) &
      checkFloor("branches", branches, opt.get("floor-branches"));
    if (!ok) {
      System.exit(1);
    }
  }

  private final Path sources;
  private final Pattern exclude;
  private final Map<String, List<String>> sourceCache = new HashMap<>();
  int removedLines;

  CleanCoverage(Path sources, Pattern exclude) {
    this.sources = sources;
    this.exclude = exclude;
  }

  /** Walk the groups and packages of the report */
  void clean(Element container) throws IOException {
    for (Element child : children(container)) {
      switch (child.getTagName()) {
        case "group":
          clean(child);
          break;
        case "package":
          cleanPackage(child, groupPath(child));
          break;
        default:
      }
    }
  }

  private void cleanPackage(Element pkg, String module) throws IOException {
    String packageName = pkg.getAttribute("name");
    for (Element sourcefile : children(pkg, "sourcefile")) {
      String fileName = sourcefile.getAttribute("name");
      List<String> source = readSource(module, packageName, fileName);
      if (source == null) {
        System.out.println("Warning: source not found: " + packageName + "/" + fileName);
        continue;
      }
      Set<Integer> excluded = excludedLines(source);
      if (excluded.isEmpty()) {
        continue;
      }
      for (Element line : children(sourcefile, "line")) {
        int nr = Integer.parseInt(line.getAttribute("nr"));
        if (!excluded.contains(nr)) {
          continue;
        }
        Map<String, long[]> delta = delta(line);
        // the source file and everything up to the report
        for (Node n = sourcefile; n instanceof Element; n = n.getParentNode()) {
          subtract((Element) n, delta);
        }
        sourcefile.removeChild(line);
        removedLines++;
      }
    }
  }

  /**
   * Line numbers, starting at 1, of the lines that match the pattern, and of their
   * continuation lines up to the line ending with {@code ;}
   */
  Set<Integer> excludedLines(List<String> source) {
    Set<Integer> excluded = new HashSet<>();
    for (int i = 0; i < source.size(); i++) {
      if (!exclude.matcher(source.get(i)).find()) {
        continue;
      }
      for (; i < source.size(); i++) {
        excluded.add(i + 1);
        if (withoutLineComment(source.get(i)).trim().endsWith(";")) {
          break;
        }
      }
    }
    return excluded;
  }

  private static String withoutLineComment(String line) {
    int idx = line.indexOf("//");
    return idx >= 0 ? line.substring(0, idx) : line;
  }

  /** Counter changes of a line: instructions, branches and the line itself */
  private static Map<String, long[]> delta(Element line) {
    long mi = Long.parseLong(line.getAttribute("mi"));
    long ci = Long.parseLong(line.getAttribute("ci"));
    long mb = Long.parseLong(line.getAttribute("mb"));
    long cb = Long.parseLong(line.getAttribute("cb"));
    Map<String, long[]> delta = new HashMap<>();
    delta.put("INSTRUCTION", new long[]{mi, ci});
    delta.put("BRANCH", new long[]{mb, cb});
    // like JaCoCo: a line with a covered instruction is covered
    delta.put("LINE", ci > 0 ? new long[]{0, 1} : new long[]{1, 0});
    return delta;
  }

  /** Subtract from the direct counters of the element, remove a counter that drops to zero */
  private static void subtract(Element e, Map<String, long[]> delta) {
    for (Element counter : children(e, "counter")) {
      long[] d = delta.get(counter.getAttribute("type"));
      if (d == null) {
        continue;
      }
      long missed = Long.parseLong(counter.getAttribute("missed")) - d[0];
      long covered = Long.parseLong(counter.getAttribute("covered")) - d[1];
      if (missed < 0 || covered < 0) {
        throw new IllegalStateException("negative counter in " + e.getAttribute("name"));
      }
      if (missed + covered == 0) {
        e.removeChild(counter);
      } else {
        counter.setAttribute("missed", Long.toString(missed));
        counter.setAttribute("covered", Long.toString(covered));
      }
    }
  }

  private List<String> readSource(String module, String packageName, String fileName)
    throws IOException {
    String key = module + "|" + packageName + "/" + fileName;
    if (sourceCache.containsKey(key)) {
      return sourceCache.get(key);
    }
    List<String> lines = null;
    for (String root : new String[]{"java", "java11"}) {
      lines = readSource(module, Paths.get("src", "main", root).resolve(packageName).resolve(fileName));
      if (lines != null) {
        break;
      }
    }
    sourceCache.put(key, lines);
    return lines;
  }

  private List<String> readSource(String module, Path relative) throws IOException {
    Path candidate = sources.resolve(module).resolve(relative);
    if (Files.isRegularFile(candidate)) {
      return Files.readAllLines(candidate, StandardCharsets.UTF_8);
    }
    try (var dirs = Files.list(sources)) {
      for (Path dir : (Iterable<Path>) dirs::iterator) {
        Path p = dir.resolve(relative);
        if (Files.isRegularFile(p)) {
          return Files.readAllLines(p, StandardCharsets.UTF_8);
        }
      }
    }
    return null;
  }

  /**
   * The totals of lines and branches of the report must be the sums of the lines
   * of the source files, a check of the subtraction.
   */
  void checkConsistency(Element report) {
    long[] lines = new long[2];
    long[] branches = new long[2];
    for (Element line : descendants(report, "line")) {
      long ci = Long.parseLong(line.getAttribute("ci"));
      long mi = Long.parseLong(line.getAttribute("mi"));
      if (ci > 0) {
        lines[1]++;
      } else if (mi > 0) {
        lines[0]++;
      }
      branches[0] += Long.parseLong(line.getAttribute("mb"));
      branches[1] += Long.parseLong(line.getAttribute("cb"));
    }
    long[] reportLines = counter(report, "LINE");
    long[] reportBranches = counter(report, "BRANCH");
    if (lines[0] != reportLines[0] || lines[1] != reportLines[1] ||
      branches[0] != reportBranches[0] || branches[1] != reportBranches[1]) {
      throw new IllegalStateException("cleaned totals do not match the lines of the report");
    }
  }

  private static boolean checkFloor(String name, long[] counter, String floor) {
    if (floor == null) {
      return true;
    }
    double min = Double.parseDouble(floor);
    double actual = (double) counter[1] / (counter[0] + counter[1]);
    if (actual < min) {
      System.out.printf(Locale.ROOT,
        "Coverage floor violated: %s covered ratio is %.4f, but expected minimum is %s%n",
        name, actual, floor);
      return false;
    }
    return true;
  }

  private static String ratio(long[] counter) {
    long total = counter[0] + counter[1];
    return String.format(Locale.ROOT, "%.4f (%d of %d)",
      total == 0 ? 1.0 : (double) counter[1] / total, counter[1], total);
  }

  /** Missed and covered of a direct counter of the element, zero if absent */
  static long[] counter(Element e, String type) {
    for (Element counter : children(e, "counter")) {
      if (type.equals(counter.getAttribute("type"))) {
        return new long[]{
          Long.parseLong(counter.getAttribute("missed")),
          Long.parseLong(counter.getAttribute("covered"))};
      }
    }
    return new long[2];
  }

  /** Name of the innermost group, which is the module */
  private static String groupPath(Element pkg) {
    Node parent = pkg.getParentNode();
    return parent instanceof Element && "group".equals(((Element) parent).getTagName()) ?
      ((Element) parent).getAttribute("name") : "";
  }

  /**
   * CSV in the format of JaCoCo, from the cleaned counters, with a row per source file
   * instead of per class: CLASS is the name of the source file without {@code .java}.
   */
  static void writeCsv(Element report, Path file) throws IOException {
    try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
      StringBuilder header = new StringBuilder("GROUP,PACKAGE,CLASS");
      for (String type : CSV_COUNTERS) {
        header.append(',').append(type).append("_MISSED,").append(type).append("_COVERED");
      }
      w.println(header);
      writeCsvRows(w, report, report.getAttribute("name"));
    }
  }

  private static void writeCsvRows(PrintWriter w, Element container, String group) {
    for (Element child : children(container)) {
      if ("group".equals(child.getTagName())) {
        writeCsvRows(w, child, group + "/" + child.getAttribute("name"));
      } else if ("package".equals(child.getTagName())) {
        String pkg = child.getAttribute("name");
        for (Element file : children(child, "sourcefile")) {
          if (children(file, "counter").isEmpty()) {
            continue;
          }
          String name = file.getAttribute("name").replaceFirst("\\.java$", "");
          StringBuilder row = new StringBuilder()
            .append(csv(group)).append(',')
            .append(csv(pkg.replace('/', '.'))).append(',')
            .append(csv(name));
          for (String type : CSV_COUNTERS) {
            long[] c = counter(file, type);
            row.append(',').append(c[0]).append(',').append(c[1]);
          }
          w.println(row);
        }
      }
    }
  }

  private static String csv(String s) {
    return s.indexOf(',') >= 0 || s.indexOf('"') >= 0 ?
      '"' + s.replace("\"", "\"\"") + '"' : s;
  }

  static List<Element> children(Element e) {
    List<Element> list = new ArrayList<>();
    for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
      if (n instanceof Element) {
        list.add((Element) n);
      }
    }
    return list;
  }

  static List<Element> children(Element e, String tag) {
    List<Element> list = new ArrayList<>();
    for (Element c : children(e)) {
      if (tag.equals(c.getTagName())) {
        list.add(c);
      }
    }
    return list;
  }

  static List<Element> descendants(Element e, String tag) {
    List<Element> list = new ArrayList<>();
    var nodes = e.getElementsByTagName(tag);
    for (int i = 0; i < nodes.getLength(); i++) {
      list.add((Element) nodes.item(i));
    }
    return list;
  }

  static Document parse(Path xml) throws Exception {
    DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
    // the report refers to report.dtd, which is not there
    f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    return f.newDocumentBuilder().parse(xml.toFile());
  }

  static void write(Document doc, Path file) throws Exception {
    Transformer t = TransformerFactory.newInstance().newTransformer();
    t.setOutputProperty(OutputKeys.DOCTYPE_PUBLIC, "-//JACOCO//DTD Report 1.1//EN");
    t.setOutputProperty(OutputKeys.DOCTYPE_SYSTEM, "report.dtd");
    t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
    t.transform(new DOMSource(doc), new StreamResult(file.toFile()));
  }

  static Map<String, String> parseArgs(String[] args) {
    Map<String, String> opt = new HashMap<>();
    for (int i = 0; i < args.length; i++) {
      if (!args[i].startsWith("--") || i + 1 >= args.length) {
        throw new IllegalArgumentException("usage: --name value, got: " + args[i]);
      }
      opt.put(args[i].substring(2), args[++i]);
    }
    return opt;
  }

  private static String require(Map<String, String> opt, String name) {
    String v = opt.get(name);
    if (v == null) {
      throw new IllegalArgumentException("missing --" + name);
    }
    return v;
  }

}
