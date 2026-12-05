"""Unit tests for scripts/coverage_gate.py. Run: python3 -m unittest discover -s scripts/tests"""
import io
import os
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import coverage_gate  # noqa: E402

HEADER = ("GROUP,PACKAGE,CLASS,INSTRUCTION_MISSED,INSTRUCTION_COVERED,BRANCH_MISSED,BRANCH_COVERED,"
          "LINE_MISSED,LINE_COVERED,COMPLEXITY_MISSED,COMPLEXITY_COVERED,METHOD_MISSED,METHOD_COVERED\n")


class CoverageGateTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)

    def tearDown(self):
        self.tmp.cleanup()

    def add_source(self, module: str, name: str = "A.java") -> None:
        path = self.root / module / "src" / "main" / "java" / "com" / "x"
        path.mkdir(parents=True, exist_ok=True)
        (path / name).write_text("class A {}", encoding="utf-8")

    def write_report(self, *rows: tuple[str, int, int]) -> None:
        report = self.root / coverage_gate.REPORT
        report.parent.mkdir(parents=True)
        body = "".join(f"{module},com.x,C{i},0,0,0,0,{missed},{covered},0,0,0,0\n"
                       for i, (module, missed, covered) in enumerate(rows))
        report.write_text(HEADER + body, encoding="utf-8")

    def run_gate(self, target: float = 95) -> tuple[int, str, str]:
        out, err = io.StringIO(), io.StringIO()
        with redirect_stderr(err), redirect_stdout(io.StringIO()):
            code = coverage_gate.gate(self.root, target, out)
        return code, out.getvalue(), err.getvalue()

    def test_no_sources_and_no_report_passes(self):
        (self.root / "config" / "src" / "main" / "java").mkdir(parents=True)
        (self.root / "config" / "src" / "main" / "java" / "package-info.java").write_text("package x;")
        code, out, _ = self.run_gate()
        self.assertEqual(code, 0)
        self.assertIn("nothing to measure", out)

    def test_sources_without_report_fail(self):
        self.add_source("guardrails")
        code, _, err = self.run_gate()
        self.assertEqual(code, 1)
        self.assertIn("missing", err)

    def test_untested_module_in_aggregate_counts_as_uncovered(self):
        # config: 1 line, covered. guardrails: 10 lines, none covered (no tests) -> 9.09%.
        self.add_source("config")
        self.write_report(("config", 0, 1), ("guardrails", 10, 0))
        code, out, err = self.run_gate()
        self.assertEqual(code, 1)
        self.assertIn("9.09%", out)
        self.assertIn("| guardrails | 0 | 10 | 0.0% |", out)
        self.assertIn("below", err)

    def test_meeting_the_target_passes_and_lists_modules(self):
        self.write_report(("config", 1, 19), ("config", 0, 20), ("guardrails", 0, 0))
        code, out, _ = self.run_gate()
        self.assertEqual(code, 0)
        self.assertIn("| config | 39 | 40 | 97.5% |", out)
        self.assertIn("| guardrails | 0 | 0 | 100.0% |", out)

    def test_empty_report_passes_only_without_sources(self):
        self.write_report(("e2e-tests/config", 0, 0))
        self.assertEqual(self.run_gate()[0], 0)
        self.add_source("config")
        self.assertEqual(self.run_gate()[0], 1)

    def test_aggregate_group_prefix_is_dropped(self):
        self.write_report(("e2e-tests/config", 0, 4))
        self.assertIn("| config | 4 | 4 | 100.0% |", self.run_gate()[1])

    def test_main_writes_the_summary_file_when_set(self):
        self.write_report(("config", 0, 10))
        summary = self.root / "summary.md"
        with mock.patch.dict(os.environ, {"GITHUB_STEP_SUMMARY": str(summary)}), redirect_stdout(io.StringIO()):
            self.assertEqual(coverage_gate.main(["--root", str(self.root), "--target", "95"]), 0)
        self.assertIn("**Project: 100.00%**", summary.read_text(encoding="utf-8"))
        with mock.patch.dict(os.environ, {}, clear=True), redirect_stdout(io.StringIO()) as out:
            self.assertEqual(coverage_gate.main(["--root", str(self.root)]), 0)
        self.assertIn("meets", out.getvalue())


if __name__ == "__main__":
    unittest.main()
