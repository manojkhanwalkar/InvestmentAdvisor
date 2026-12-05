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
    """Order IDs as the spec lists its sections (REG first, V2 last), then by number."""
    prefix, _, rest = req_id.partition("-")
    number = re.match(r"\d+", rest)
    return (PREFIX_ORDER.index(prefix), int(number.group(0)) if number else 0, rest)


def normalise(line: str) -> str:
    """A table row with the spacing around its cells removed, for comparing headers."""
    return "|".join(cell.strip() for cell in line.strip().strip("|").split("|"))


def parse_rows(text: str) -> list[Row]:
    """The data rows of every four-column table in the matrix; header and separator rows are skipped."""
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


TEST_ANNOTATIONS = r"@(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b"
COMMENTS = re.compile(r"//[^\n]*|/\*.*?\*/", re.DOTALL)


def strip_comments(source: str) -> str:
    """Source text with `//` and `/* */` comments blanked, so commented-out tests are not found."""
    return COMMENTS.sub(" ", source)


def java_test_exists(root: Path, reference: str) -> bool:
    """`FQN#method` names a JUnit test method: annotated, not commented out. A nested test class may
    be written `Outer.Inner` or `Outer$Inner`; the method is searched in the top-level class file."""
    fqn, _, method = reference.partition("#")
    if not fqn or not re.fullmatch(r"[A-Za-z_]\w*", method) or not re.fullmatch(r"[A-Za-z_][\w.$]*", fqn):
        return False
    parts = fqn.replace("$", ".").split(".")
    declaration = re.compile(
        TEST_ANNOTATIONS + r"(?:\([^)]*\))?"            # the test annotation and its arguments
        r"(?:\s*@[\w.]+(?:\([^)]*\))?)*\s*"          # other annotations
        r"(?:(?:public|protected|private|static|final|abstract)\s+)*"
        r"[\w<>\[\],.?\s]*?\b" + re.escape(method) + r"\s*\(")
    for source_set in root.glob("*/src/test/java"):
        # Try the longest package-qualified prefix first: com.x.Outer.Inner -> com/x/Outer.java.
        for end in range(len(parts), 0, -1):
            candidate = source_set / Path(*parts[:end]).with_suffix(".java")
            if candidate.is_file():
                if declaration.search(strip_comments(candidate.read_text(encoding="utf-8"))):
                    return True
                break
    return False


def inside(root: Path, value: str) -> Path | None:
    """The repository file a reference names, or None when it would leave the repository."""
    path = (root / value).resolve()
    return path if path.is_relative_to(root.resolve()) else None


def js_test_exists(root: Path, reference: str) -> bool:
    """`js: <path>#<name>` names a `test('<name>', …)` or `it('<name>', …)` call in that file."""
    path, _, name = reference.partition("#")
    file = inside(root, path.strip())
    if not name.strip() or file is None or not file.is_file():
        return False
    call = re.compile(r"\b(?:test|it)\s*\(\s*(['\"`])" + re.escape(name.strip()) + r"\1")
    return bool(call.search(strip_comments(file.read_text(encoding="utf-8"))))


def verification_errors(root: Path, row: Row) -> list[str]:
    """Problems with one row's Verification entries (separated by `;` or `<br>`)."""
    errors = []
    entries = [entry.strip() for entry in re.split(r";|<br>", row.verification) if entry.strip()]
    if not entries and row.status != "planned":
        errors.append(f"line {row.line}: {row.req_id} has no verification but status is '{row.status}'")
    for entry in entries:
        entry = entry.strip("`")
        kind, sep, value = entry.partition(":")
        if sep and kind.strip() in ("inspection", "doc"):
            file = inside(root, value.strip().strip("`"))
            if file is None or not file.is_file():
                errors.append(f"line {row.line}: {row.req_id}: file not found: {value.strip()}")
        elif sep and kind.strip() == "js":
            if not js_test_exists(root, value.strip().strip("`")):
                errors.append(f"line {row.line}: {row.req_id}: JS test not found: {value.strip()}")
        elif not java_test_exists(root, entry):
            errors.append(f"line {row.line}: {row.req_id}: Java test not found: {entry}")
    return errors


def check(root: Path) -> list[str]:
    """Every WR-1 problem in docs/traceability.md; an empty list means the check passes."""
    matrix = root / "docs" / "traceability.md"
    if not matrix.is_file():
        return [f"{matrix} not found"]
    expected = spec_ids(root)
    if not expected:
        return ["no requirement IDs found in docs/spec/*.md"]
    text = matrix.read_text(encoding="utf-8")
    table_lines = [line for line in text.splitlines() if line.strip().startswith("|")]
    if not table_lines or normalise(table_lines[0]) != normalise(HEADER):
        return [f"docs/traceability.md: the table header must be: {HEADER}"]
    rows = parse_rows(text)
    errors = []
    first_line: dict[str, int] = {}
    for row in rows:
        if row.req_id in first_line:
            errors.append(f"line {row.line}: {row.req_id} already has a row (line {first_line[row.req_id]})")
        first_line.setdefault(row.req_id, row.line)
    seen = {row.req_id for row in rows}
    for missing in sorted(expected - seen, key=sort_key):
        errors.append(f"{missing}: no row in docs/traceability.md")
    for row in rows:
        if row.req_id not in expected:
            errors.append(f"line {row.line}: {row.req_id} is not an in-scope ID in docs/spec/")
        errors.extend(verification_errors(root, row))
    return errors


def main(argv: list[str] | None = None) -> int:
    """Command-line entry point: prints the problems and returns the exit code (0 pass, 1 fail)."""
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
