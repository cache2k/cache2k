#!/usr/bin/env python3
"""Line and branch coverage of the aggregated JaCoCo report as a Markdown table.

Reads the report level counters of `jacoco.xml`, the totals of the HTML report and of the
coverage floor. Not the sums of the rows of `jacoco.csv`: these count a line shared by several
classes of one source file once per class.

Usage: coverage_summary.py JACOCO_XML
"""

import sys
import xml.etree.ElementTree as ET

COUNTERS = (("LINE", "Lines"), ("BRANCH", "Branches"))


def read_totals(path):
    """Covered and total count per counter type, e.g. `{"LINE": (8898, 9385), ...}`."""
    report = ET.parse(path).getroot()
    totals = {}
    # the direct children of the root are the totals, the nested ones belong to groups,
    # packages and classes
    for counter in report.findall("counter"):
        covered = int(counter.get("covered"))
        totals[counter.get("type")] = (covered, covered + int(counter.get("missed")))
    return totals


def render(totals):
    lines = ["### Coverage", "", "| Counter | Covered |", "|---|---|"]
    for counter, label in COUNTERS:
        covered, total = totals.get(counter, (0, 0))
        percent = 100.0 * covered / total if total else 100.0
        lines.append(f"| {label} | {percent:.1f} % ({covered} of {total}) |")
    return "\n".join(lines) + "\n"


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__.strip().splitlines()[-1])
    print(render(read_totals(sys.argv[1])), end="")
