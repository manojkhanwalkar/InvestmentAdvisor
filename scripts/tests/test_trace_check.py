"""Unit tests for scripts/trace_check.py (WR-1). Run: python3 -m unittest discover -s scripts/tests"""
import io
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import trace_check  # noqa: E402

HEADER = "| ReqID | Implementation (class/file) | Verification | Status |\n|---|---|---|---|\n"


class TraceCheckTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        (self.root / "docs" / "spec").mkdir(parents=True)
        (self.root / "docs" / "spec" / "spec.md").write_text(
            "REG-1 and ORC-8, also C-5 (excluded), TST-4. Not an ID: XREG-1, REG-12x9.\n", encoding="utf-8")
        test_dir = self.root / "orchestrator" / "src" / "test" / "java" / "com" / "x"
        test_dir.mkdir(parents=True)
        (test_dir / "FooTest.java").write_text("class FooTest { @Test void handlesIt() {} }", encoding="utf-8")
        (self.root / "ui").mkdir()
        (self.root / "ui" / "app.test.js").write_text("test('renders banner', () => {});", encoding="utf-8")
        (self.root / "docs" / "design.md").write_text("design", encoding="utf-8")

    def tearDown(self):
        self.tmp.cleanup()

    def write_matrix(self, rows: str) -> None:
        (self.root / "docs" / "traceability.md").write_text(HEADER + rows, encoding="utf-8")

    def test_spec_ids_excludes_c5_and_respects_word_boundaries(self):
        self.assertEqual(trace_check.spec_ids(self.root), {"REG-1", "ORC-8", "TST-4"})

    def test_all_verification_kinds_pass(self):
        self.write_matrix(
            "| REG-1 | x | com.x.FooTest#handlesIt | done |\n"
            "| ORC-8 | x | js: ui/app.test.js#renders banner; doc: docs/design.md | done |\n"
            "| TST-4 | x | inspection: docs/design.md | done |\n")
        self.assertEqual(trace_check.check(self.root), [])

    def test_missing_row_fails(self):
        self.write_matrix("| REG-1 | x |  | planned |\n| ORC-8 | x |  | planned |\n")
        self.assertEqual(trace_check.check(self.root), ["TST-4: no row in docs/traceability.md"])

    def test_unknown_id_fails(self):
        self.write_matrix("| REG-1 | | | planned |\n| ORC-8 | | | planned |\n| TST-4 | | | planned |\n"
                          "| REG-99 | | | planned |\n")
        self.assertTrue(any("REG-99 is not an in-scope ID" in e for e in trace_check.check(self.root)))

    def test_missing_java_test_or_method_fails(self):
        self.write_matrix("| REG-1 | x | com.x.FooTest#absent | done |\n"
                          "| ORC-8 | x | com.x.MissingTest#handlesIt | done |\n"
                          "| TST-4 | x | not a reference | done |\n")
        errors = trace_check.check(self.root)
        self.assertEqual(3, len(errors), errors)
        self.assertTrue(all("Java test not found" in e for e in errors))

    def test_missing_js_test_and_files_fail(self):
        self.write_matrix("| REG-1 | x | js: ui/app.test.js#other name | done |\n"
                          "| ORC-8 | x | doc: docs/nope.md | done |\n"
                          "| TST-4 | x | inspection: docs/missing.md | done |\n")
        errors = trace_check.check(self.root)
        self.assertEqual(3, len(errors), errors)

    def test_empty_verification_only_allowed_when_planned(self):
        self.write_matrix("| REG-1 | x |  | planned |\n| ORC-8 | x |  | done |\n| TST-4 | x |  | Planned |\n")
        errors = trace_check.check(self.root)
        self.assertEqual(1, len(errors), errors)
        self.assertIn("ORC-8 has no verification", errors[0])

    def test_missing_matrix_or_spec(self):
        self.assertIn("not found", trace_check.check(self.root)[0])
        for spec in (self.root / "docs" / "spec").glob("*.md"):
            spec.unlink()
        self.write_matrix("")
        self.assertEqual(trace_check.check(self.root), ["no requirement IDs found in docs/spec/*.md"])

    def write_test_class(self, body: str) -> None:
        path = self.root / "orchestrator" / "src" / "test" / "java" / "com" / "x" / "BarTest.java"
        path.write_text(body, encoding="utf-8")

    def matrix_naming(self, reference: str) -> list[str]:
        self.write_matrix(f"| REG-1 | x | {reference} | done |\n| ORC-8 | | | planned |\n| TST-4 | | | planned |\n")
        return trace_check.check(self.root)

    def test_commented_out_and_unannotated_methods_are_not_tests(self):
        self.write_test_class("""class BarTest {
            // @Test void removed() {}
            /* @Test
               void blockRemoved() {} */
            private void helper() {}
            @Test void real() {}
        }""")
        for method in ("removed", "blockRemoved", "helper"):
            self.assertTrue(self.matrix_naming(f"com.x.BarTest#{method}"), method)
        self.assertEqual(self.matrix_naming("com.x.BarTest#real"), [])

    def test_annotated_variants_nested_classes_and_factories_are_tests(self):
        self.write_test_class("""class BarTest {
            @ParameterizedTest
            @ValueSource(strings = {"a", "b"})
            public void param(String s) {}
            @org.junit.jupiter.api.Tag("REQ-ORC-8") @RepeatedTest(3) void repeated() {}
            @TestFactory Stream<DynamicTest> dyn() { return Stream.empty(); }
            @Nested class Inner { @Test void inner() {} }
        }""")
        for reference in ("com.x.BarTest#param", "com.x.BarTest#repeated", "com.x.BarTest#dyn",
                          "com.x.BarTest.Inner#inner", "com.x.BarTest$Inner#inner"):
            self.assertEqual(self.matrix_naming(reference), [], reference)
        self.assertTrue(self.matrix_naming("com.x.BarTest#bad name"))

    def test_js_reference_must_match_a_whole_test_name(self):
        (self.root / "ui" / "more.test.js").write_text(
            "it(\"opens\", () => {});\n// test('hidden', () => {});\nconst t = 'banner';", encoding="utf-8")
        self.assertEqual(self.matrix_naming("js: ui/more.test.js#opens"), [])
        self.assertTrue(self.matrix_naming("js: ui/more.test.js#hidden"))
        self.assertTrue(self.matrix_naming("js: ui/app.test.js#banner"))
        self.assertTrue(self.matrix_naming("js: ui/app.test.js#"))

    def test_paths_outside_the_repository_are_rejected(self):
        outside = Path(self.tmp.name).parent / "outside-trace.md"
        outside.write_text("x", encoding="utf-8")
        self.addCleanup(outside.unlink)
        self.assertTrue(self.matrix_naming("doc: ../outside-trace.md"))
        self.assertTrue(self.matrix_naming(f"doc: {outside}"))
        self.assertTrue(self.matrix_naming("js: ../outside-trace.md#x"))

    def test_duplicate_rows_fail(self):
        self.write_matrix("| REG-1 | | | planned |\n| REG-1 | | | planned |\n"
                          "| ORC-8 | | | planned |\n| TST-4 | | | planned |\n")
        errors = trace_check.check(self.root)
        self.assertEqual(1, len(errors), errors)
        self.assertIn("REG-1 already has a row (line 3)", errors[0])

    def test_wrong_table_header_fails(self):
        (self.root / "docs" / "traceability.md").write_text(
            "| ReqID | Verification | Implementation | Status |\n|---|---|---|---|\n| REG-1 | | | planned |\n",
            encoding="utf-8")
        self.assertIn("table header", trace_check.check(self.root)[0])

    def test_sort_key_orders_by_prefix_then_number(self):
        ids = ["V2-1", "REG-10", "REG-2", "C-3", "REV-4a"]
        self.assertEqual(sorted(ids, key=trace_check.sort_key), ["REG-2", "REG-10", "C-3", "REV-4a", "V2-1"])

    def test_main_reports_result(self):
        self.write_matrix("| REG-1 | | | planned |\n| ORC-8 | | | planned |\n| TST-4 | | | planned |\n")
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(trace_check.main(["--root", str(self.root)]), 0)
        self.assertIn("3 requirement IDs", out.getvalue())
        self.write_matrix("")
        with redirect_stderr(io.StringIO()):
            self.assertEqual(trace_check.main(["--root", str(self.root)]), 1)


if __name__ == "__main__":
    unittest.main()
