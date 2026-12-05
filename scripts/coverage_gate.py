#!/usr/bin/env python3
"""Project line-coverage gate (owner rule: 95%).

Reads the JaCoCo aggregate report that `e2e-tests` builds with `report-aggregate`. The aggregate holds
every module's classes, so a module whose code no test runs counts as uncovered instead of being left
out, and the end-to-end tests count towards the modules they exercise.

Passes without a report only when the repository holds no production Java source at all.
Writes a per-module table to $GITHUB_STEP_SUMMARY when set, else to stdout.

Usage: coverage_gate.py [--root DIR] [--target PERCENT]
"""
from __future__ import annotations

import argparse
import csv
import os
import sys
from collections import defaultdict
from pathlib import Path

REPORT = Path("e2e-tests/target/site/jacoco-aggregate/jacoco.csv")


def production_sources(root: Path) -> list[Path]:
    """Production Java files in every module (package-info files do not count)."""
    return [path for path in root.glob("*/src/main/java/**/*.java") if path.name != "package-info.java"]


def module_totals(report: Path) -> dict[str, tuple[int, int]]:
    """(covered, total) lines per module (the report's GROUP column)."""
    totals: dict[str, list[int]] = defaultdict(lambda: [0, 0])
    with report.open(encoding="utf-8", newline="") as handle:
        for row in csv.DictReader(handle):
            missed, covered = int(row["LINE_MISSED"]), int(row["LINE_COVERED"])
            module = row["GROUP"].rsplit("/", 1)[-1]  # the aggregate writes "e2e-tests/<module>"
            totals[module][0] += covered
            totals[module][1] += missed + covered
    return {module: (covered, total) for module, (covered, total) in totals.items()}


def summary(totals: dict[str, tuple[int, int]], percent: float, target: float) -> str:
    """The Markdown coverage table for the job summary."""
    lines = ["### Line coverage", "", "| Module | Covered | Lines | Coverage |", "|---|---:|---:|---:|"]
    for module in sorted(totals):
        covered, total = totals[module]
        lines.append(f"| {module} | {covered} | {total} | {100 * covered / total if total else 100:.1f}% |")
    lines += ["", f"**Project: {percent:.2f}%** (target {target:g}%)", ""]
    return "\n".join(lines)


def gate(root: Path, target: float, out) -> int:
    """Check the aggregate report against the target; returns the exit code (0 pass, 1 fail)."""
    report = root / REPORT
    totals = module_totals(report) if report.is_file() else {}
    covered = sum(c for c, _ in totals.values())
    total = sum(t for _, t in totals.values())
    if total == 0:
        # Before the first production class, JaCoCo writes no report or an empty one. That is the
        # only case that passes without a measurement.
        if production_sources(root):
            print(f"{REPORT} is missing or has no lines: run ./mvnw verify first.", file=sys.stderr)
            return 1
        print("No production Java sources yet; nothing to measure.", file=out)
        return 0
    percent = 100 * covered / total
    print(summary(totals, percent, target), file=out)
    if percent < target:
        print(f"Line coverage {percent:.2f}% is below the {target:g}% target.", file=sys.stderr)
        return 1
    print(f"Line coverage {percent:.2f}% meets the {target:g}% target.")
    return 0


def main(argv: list[str] | None = None) -> int:
    """Command-line entry point; writes the table to $GITHUB_STEP_SUMMARY when it is set."""
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--target", type=float, default=95.0)
    args = parser.parse_args(argv)
    summary_file = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_file:
        with open(summary_file, "a", encoding="utf-8") as out:
            return gate(args.root, args.target, out)
    return gate(args.root, args.target, sys.stdout)


if __name__ == "__main__":
    sys.exit(main())
