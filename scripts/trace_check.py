#!/usr/bin/env python3
"""Traceability check (WR-1).

Fails when:
  * an in-scope requirement ID in docs/spec/*.md has no row in docs/traceability.md;
  * a row names an ID that is not in the spec (a typo);
  * a row's Verification names a Java test (FQN#method) that does not exist in any
    */src/test/java source set, a `js: <path>#<test name>` that does not exist, or an
    `inspection: <file>` / `doc: <file>` file that does not exist;
  * a row has an empty Verification and its Status is not `planned`.

Usage: trace_check.py [--root DIR]
"""
from __future__ import annotations

import argparse
import re
import sys
from dataclasses import dataclass
from pathlib import Path

ID_PATTERN = re.compile(
    r"\b(REG|STK|C|ARC|CON|UI|ORC|RES|REC|REV|GRD|SEC|PRV|PRM|PLN|DAT|TST|V2)-\d+[a-z]?\b"
)
EXCLUDED_IDS = {"C-5"}  # C-5 moved to WR-5 and is not in scope (WR-1).
PREFIX_ORDER = ["REG", "STK", "C", "ARC", "CON", "UI", "ORC", "RES", "REC", "REV",
                "GRD", "SEC", "PRV", "PRM", "PLN", "DAT", "TST", "V2"]
HEADER = "| ReqID | Implementation (class/file) | Verification | Status |"


@dataclass(frozen=True)
class Row:
    req_id: str
    implementation: str
    verification: str
    status: str
    line: int


def spec_ids(root: Path) -> set[str]:
    """Every distinct in-scope requirement ID in docs/spec/*.md."""
    ids: set[str] = set()
    for spec in sorted((root / "docs" / "spec").glob("*.md")):
        for match in ID_PATTERN.finditer(spec.read_text(encoding="utf-8")):
            ids.add(match.group(0))
    return ids - EXCLUDED_IDS


def sort_key(req_id: str) -> tuple[int, int, str]:
    prefix, _, rest = req_id.partition("-")
    number = re.match(r"\d+", rest)
    return (PREFIX_ORDER.index(prefix), int(number.group(0)) if number else 0, rest)


def parse_rows(text: str) -> list[Row]:
    rows = []
    for lineno, line in enumerate(text.splitlines(), start=1):
        stripped = line.strip()
        if not stripped.startswith("|"):
            continue
        cells = [cell.strip() for cell in stripped.strip("|").split("|")]
        if len(cells) != 4 or cells[0] in ("ReqID", "") or set(cells[0]) <= set("-: "):
            continue
        rows.append(Row(cells[0].strip("`"), cells[1], cells[2], cells[3].lower(), lineno))
    return rows


def java_test_exists(root: Path, reference: str) -> bool:
    fqn, _, method = reference.partition("#")
    if not fqn or not method or not re.fullmatch(r"[A-Za-z_][\w.]*", fqn):
        return False
    relative = Path(*fqn.split(".")).with_suffix(".java")
    method_decl = re.compile(r"\bvoid\s+" + re.escape(method) + r"\s*\(")
    for source_set in root.glob("*/src/test/java"):
        candidate = source_set / relative
        if candidate.is_file() and method_decl.search(candidate.read_text(encoding="utf-8")):
            return True
    return False


def js_test_exists(root: Path, reference: str) -> bool:
    path, _, name = reference.partition("#")
    file = root / path.strip()
    return bool(name.strip()) and file.is_file() and name.strip() in file.read_text(encoding="utf-8")


def verification_errors(root: Path, row: Row) -> list[str]:
    errors = []
    entries = [entry.strip() for entry in re.split(r";|<br>", row.verification) if entry.strip()]
    if not entries and row.status != "planned":
        errors.append(f"line {row.line}: {row.req_id} has no verification but status is '{row.status}'")
    for entry in entries:
        entry = entry.strip("`")
        kind, sep, value = entry.partition(":")
        if sep and kind.strip() in ("inspection", "doc"):
            if not (root / value.strip().strip("`")).is_file():
                errors.append(f"line {row.line}: {row.req_id}: file not found: {value.strip()}")
        elif sep and kind.strip() == "js":
            if not js_test_exists(root, value.strip().strip("`")):
                errors.append(f"line {row.line}: {row.req_id}: JS test not found: {value.strip()}")
        elif not java_test_exists(root, entry):
            errors.append(f"line {row.line}: {row.req_id}: Java test not found: {entry}")
    return errors


def check(root: Path) -> list[str]:
    matrix = root / "docs" / "traceability.md"
    if not matrix.is_file():
        return [f"{matrix} not found"]
    expected = spec_ids(root)
    if not expected:
        return ["no requirement IDs found in docs/spec/*.md"]
    rows = parse_rows(matrix.read_text(encoding="utf-8"))
    errors = []
    seen = {row.req_id for row in rows}
    for missing in sorted(expected - seen, key=sort_key):
        errors.append(f"{missing}: no row in docs/traceability.md")
    for row in rows:
        if row.req_id not in expected:
            errors.append(f"line {row.line}: {row.req_id} is not an in-scope ID in docs/spec/")
        errors.extend(verification_errors(root, row))
    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent.parent)
    args = parser.parse_args(argv)
    errors = check(args.root)
    for error in errors:
        print(error, file=sys.stderr)
    if errors:
        print(f"Traceability check failed: {len(errors)} problem(s).", file=sys.stderr)
        return 1
    print(f"Traceability check passed: {len(spec_ids(args.root))} requirement IDs covered.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
