#!/usr/bin/env python3
"""Summarise repeated test runs to find flaky tests.

Reads one directory per run, each holding the JUnit XML reports of Surefire and Failsafe
(`TEST-*.xml`), a file `exit-code` with the exit code of Maven and, if coverage was measured, the
JaCoCo report `jacoco.xml`. Writes a Markdown report: the tests that failed, how often and in
which runs, an overview per run with its line and branch coverage, and the lines whose coverage
differs between runs: a test path that depends on timing, a defect like a flaky test.

Usage: flaky_report.py RUNS_DIR [REPORT_FILE]
Exit code 1 if any test failed or any run ended with a build error, so the workflow fails.
"""

import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

from coverage_summary import read_totals

FAILURE_TAGS = ("failure", "error")
MESSAGE_LIMIT = 160


def main():
    runs_dir = Path(sys.argv[1])
    report_file = Path(sys.argv[2]) if len(sys.argv) > 2 else None
    runs = sorted((d for d in runs_dir.iterdir() if d.is_dir()), key=run_number)
    failures = defaultdict(list)  # test id -> [(run, message)]
    overview = []
    line_coverage = []  # per run with a coverage report: {(source file, line): (ci, cb, total b)}
    for run in runs:
        totals = read_run(run, failures)
        overview.append((run.name, totals, read_exit_code(run), read_coverage(run)))
        if (run / "jacoco.xml").exists():
            line_coverage.append(read_line_coverage(run / "jacoco.xml"))
    report = render(len(runs), failures, overview) + render_varying(varying_lines(line_coverage))
    if report_file:
        report_file.write_text(report)
    print(report)
    build_errors = any(code not in ("0", None) and totals["failed"] == 0
                       for _, totals, code, _ in overview)
    return 1 if failures or build_errors else 0


def run_number(directory):
    """Sort `run-2` before `run-10`."""
    digits = "".join(c for c in directory.name if c.isdigit())
    return int(digits) if digits else 0


def read_run(run, failures):
    """Count the test cases of one run and record each failed one under its test id."""
    totals = {"tests": 0, "failed": 0, "skipped": 0}
    for report in sorted(run.rglob("TEST-*.xml")):
        try:
            root = ET.parse(report).getroot()
        except ET.ParseError as e:
            # a test JVM that died while writing, counted like a failure of the whole class
            failures[report.stem.removeprefix("TEST-")].append((run.name, f"unreadable report: {e}"))
            totals["failed"] += 1
            continue
        for case in root.iter("testcase"):
            totals["tests"] += 1
            problem = next((case.find(tag) for tag in FAILURE_TAGS if case.find(tag) is not None),
                           None)
            if problem is not None:
                totals["failed"] += 1
                failures[test_id(case)].append((run.name, message(problem)))
            elif case.find("skipped") is not None:
                totals["skipped"] += 1
    return totals


def test_id(case):
    """`Class#method`, the class alone for a failure outside a method, e.g. in `@BeforeAll`."""
    name = case.get("name") or ""
    classname = case.get("classname") or "unknown"
    return f"{classname}#{name}" if name else classname


def message(problem):
    """First line of the failure, shortened to fit a table cell."""
    text = (problem.get("message") or problem.get("type") or problem.text or "").strip()
    first = text.splitlines()[0] if text else ""
    if len(first) > MESSAGE_LIMIT:
        first = first[:MESSAGE_LIMIT] + "..."
    return first.replace("|", "\\|")


def read_exit_code(run):
    path = run / "exit-code"
    return path.read_text().strip() if path.exists() else None


def read_coverage(run):
    """Covered and total lines and branches of the whole bundle, `None` without a report."""
    path = run / "jacoco.xml"
    if not path.exists():
        return None
    totals = read_totals(path)
    return {counter: totals.get(counter, (0, 0)) for counter in ("LINE", "BRANCH")}


def read_line_coverage(path):
    """Covered instructions and branches and the branch count per line of every source file."""
    lines = {}
    for package in ET.parse(path).getroot().iter("package"):
        for source in package.findall("sourcefile"):
            name = f"{package.get('name')}/{source.get('name')}"
            for line in source.findall("line"):
                cb = int(line.get("cb"))
                lines[(name, int(line.get("nr")))] = (int(line.get("ci")), cb, cb + int(line.get("mb")))
    return lines


def varying_lines(line_coverage):
    """Lines whose covered instructions or branches differ between runs, sorted by file and line:
    `(source file, line, runs with the line covered, run count, min and max covered branches,
    branches)`. Empty with fewer than two coverage reports."""
    if len(line_coverage) < 2:
        return []
    keys = set().union(*line_coverage)
    result = []
    for key in sorted(keys):
        states = [run.get(key, (0, 0, 0)) for run in line_coverage]
        if len({(ci, cb) for ci, cb, _ in states}) > 1:
            covered_runs = sum(1 for ci, _, _ in states if ci > 0)
            branches = [cb for _, cb, _ in states]
            total = max(b for _, _, b in states)
            result.append((key[0], key[1], covered_runs, len(states), min(branches), max(branches),
                           total))
    return result


def render_varying(varying):
    if not varying:
        return ""
    lines = ["", "### Coverage that differs between runs", "",
             "A test path that depends on timing; cover it deterministically.", "",
             "| Source file | Line | Covered in runs | Branches covered |", "|---|---|---|---|"]
    for name, nr, covered_runs, runs, low, high, total in varying:
        branches = (f"{low} of {total}" if low == high else f"{low} to {high} of {total}") \
            if total else "-"
        lines.append(f"| `{name}` | {nr} | {covered_runs} of {runs} | {branches} |")
    return "\n".join(lines) + "\n"


def coverage_cells(coverage, counter):
    """Covered, total and percent as three table cells, `-` if the run has no coverage report."""
    if coverage is None:
        return "- | - | -"
    covered, total = coverage[counter]
    percent = 100.0 * covered / total if total else 100.0
    return f"{covered} | {total} | {percent:.2f}%"


def render(run_count, failures, overview):
    lines = [f"## Flaky test hunt, runs: {run_count}", ""]
    if failures:
        lines += ["| Test | Failed | Runs | First message |", "|---|---|---|---|"]
        ranked = sorted(failures.items(), key=lambda item: (-len(item[1]), item[0]))
        for test, occurrences in ranked:
            run_names = ", ".join(name.removeprefix("run-") for name, _ in occurrences)
            lines.append(f"| `{test}` | {len(occurrences)} of {run_count} | {run_names} "
                         f"| {occurrences[0][1]} |")
    else:
        lines.append("No test failed.")
    lines += ["", "| Run | Tests | Failed | Skipped | Maven exit "
              "| Lines covered | Lines | Lines % | Branches covered | Branches | Branches % |",
              "|---|---|---|---|---|---|---|---|---|---|---|"]
    for name, totals, code, coverage in overview:
        lines.append(f"| {name} | {totals['tests']} | {totals['failed']} | {totals['skipped']} "
                     f"| {code if code is not None else '?'} "
                     f"| {coverage_cells(coverage, 'LINE')} | {coverage_cells(coverage, 'BRANCH')} |")
    build_errors = [name for name, totals, code, _ in overview
                    if code not in ("0", None) and totals["failed"] == 0]
    if build_errors:
        lines += ["", "Maven failed without a failed test (build error, crashed or timed out "
                  f"test JVM) in: {', '.join(build_errors)}. See the logs of these runs."]
    return "\n".join(lines) + "\n"


if __name__ == "__main__":
    sys.exit(main())
