"""Checks that settings kept in two places agree. Run: python3 -m unittest discover -s scripts/tests"""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent


class RepoConsistencyTest(unittest.TestCase):
    def test_dynamodb_local_image_matches_in_pom_and_compose(self):
        # Dependabot bumps docker-compose.yml only; the tests read the tag from pom.xml.
        pom = re.search(r"<dynamodb-local.image>([^<]+)</dynamodb-local.image>",
                        (ROOT / "pom.xml").read_text(encoding="utf-8")).group(1)
        compose = re.search(r"image:\s*(amazon/dynamodb-local:\S+)",
                            (ROOT / "docker-compose.yml").read_text(encoding="utf-8")).group(1)
        self.assertEqual(pom, compose)


if __name__ == "__main__":
    unittest.main()
