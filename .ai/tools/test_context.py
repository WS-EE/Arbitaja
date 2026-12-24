"""Check section boundaries and rule coverage against tracked repository paths."""

import fnmatch
import re
import subprocess
import unittest
from pathlib import Path

from section import select

ROOT = Path(__file__).resolve().parents[2]


class SectionTest(unittest.TestCase):
    def test_subtree(self):
        page = "# Page\nHeader\n## First\nOther\n## Second\nIntro\n### Sub\nText\n## Last"
        self.assertEqual(select(page), "# Page\n## First\n## Second\n### Sub\n## Last")
        self.assertEqual(select(page, "second"), "# Page\nHeader\n## Second\nIntro\n### Sub\nText")
        self.assertEqual(select(page, "Sub"), "# Page\nHeader\n## Second\nIntro\n### Sub\nText")

    def test_parent_warning_before_sibling(self):
        page = "# Page\n## Parent\nWarning\n### Skip\nOther\n### Target\nText"
        self.assertEqual(select(page, "Target"), "# Page\n## Parent\nWarning\n### Target\nText")

    def test_fenced_headings(self):
        page = "# Page\n## A\n````md\n```\n## B\n````\n~~~\n## C\n~~~\n## D"
        self.assertEqual(select(page), "# Page\n## A\n## D")
        self.assertEqual(select(page, "A"), page.split("\n## D")[0])

    def test_unknown_or_ambiguous(self):
        for heading in ("missing", "same"):
            with self.assertRaises(ValueError):
                select("# Page\n## Same\n## Same", heading)

    def test_api_key_limits(self):
        page = ROOT / "docs/operations/configuration.md"
        excerpt = select(page.read_text(encoding="utf-8"), "API key limits")
        self.assertIn("API_KEY_DEFAULT_LIFETIME_DAYS", excerpt)
        self.assertNotIn("### Other settings", excerpt)


class RuleTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.matches = {}
        for rule in sorted((ROOT / ".ai/rules").glob("*.md")):
            text = rule.read_text(encoding="utf-8")
            if rule.stem == "documentation":
                if text.startswith("---"):
                    raise AssertionError("documentation.md must always apply")
                continue
            header = text.split("---\n", 2)
            if len(header) != 3 or not header[1].startswith("paths:\n"):
                raise AssertionError(f"Missing paths in {rule}")
            paths = set()
            for item in header[1].splitlines()[1:]:
                pattern = re.fullmatch(r'  - "([^"]+)"', item)
                if not pattern:
                    raise AssertionError(f"Invalid path in {rule}: {item}")
                names = subprocess.check_output(
                    ["git", "ls-files", "-z", ":(glob)" + pattern[1]], cwd=ROOT, text=True
                )
                if not names:
                    raise AssertionError(f"Unused path in {rule}: {item}")
                paths.update(names.rstrip("\0").split("\0"))
            cls.matches[rule.stem] = paths

    def rules(self, path):
        return {name for name, paths in self.matches.items() if path in paths}

    def test_reference_pages(self):
        # Decision 0008. A page can cover more than one area.
        areas = {
            "agent": ("docs/app/scoring-agents.md", "docs/operations/scoring-agent.md"),
            "backend-common": ("docs/security.md", "docs/operations/configuration.md"),
            "backend-hexagonal": ("docs/admin/**", "docs/app/**"),
            "database": ("docs/database/**",),
            "deployment": ("docs/operations/**",),
            "frontend": ("docs/admin/**", "docs/judge/**"),
        }
        tracked = subprocess.check_output(
            ["git", "ls-files", "-z", "docs"], cwd=ROOT, text=True
        )
        pages = set(tracked.rstrip("\0").split("\0"))
        for path in pages:
            expected = {"contracts"}
            for area, patterns in areas.items():
                if any(fnmatch.fnmatchcase(path, pattern) for pattern in patterns):
                    expected.add(area + "-reference")
            self.assertEqual(self.rules(path), expected, path)
        for area in areas:
            self.assertEqual(self.matches[area + "-reference"] - pages, self.matches[area], area)

    def test_backend_modules_and_tests(self):
        files = subprocess.check_output(
            ["git", "ls-files", "app/backend/src/*/java/*.java"], cwd=ROOT, text=True
        ).splitlines()
        self.assertTrue(files)
        for path in files:
            rules = self.rules(path)
            self.assertIn("backend-hexagonal", rules, path)
            if "Test/" in path:
                self.assertIn("backend-testing", rules, path)
            module = re.search(r"/backend/(pam|competition|scoring)/", path)
            if module:
                scoped = {"backend-pam", "backend-competition", "backend-scoring"}
                self.assertEqual(rules & scoped, {"backend-" + module[1]}, path)

    def test_frontend(self):
        for path, topic in (
            ("router/index.ts", "routes"),
            ("components/generic/competitions/competitionShow.vue", "competition"),
            ("components/generic/userEdit/userProfile.vue", "accounts"),
        ):
            rules = self.rules("app/frontend/src/" + path)
            self.assertTrue({"frontend", "frontend-" + topic} <= rules, path)
        self.assertEqual(self.rules("app/frontend/src/utils/errors.ts"),
                         {"contracts", "frontend", "frontend-reference"})
