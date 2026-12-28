"""실제 문서 검사기를 격리 파일에 실행해 D15 정책 회귀를 확인한다."""

import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

import yaml


ROOT = Path(__file__).resolve().parents[2]


class DocsPolicyTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temporary = tempfile.TemporaryDirectory(prefix="studyroom-doc-policy-")
        cls.addClassCleanup(cls.temporary.cleanup)
        cls.workspace = Path(cls.temporary.name)
        shutil.copytree(ROOT / "docs", cls.workspace / "docs")
        for name in ("README.md", "backend", "frontend", "scripts", ".github",
                     "compose.yaml", ".env.example", ".gitignore"):
            (cls.workspace / name).symlink_to(ROOT / name)
        cls.original = (ROOT / "docs/api.yaml").read_text()

    def setUp(self):
        self.spec = yaml.safe_load(self.original)

    def run_validator(self):
        (self.workspace / "docs/api.yaml").write_text(
            yaml.safe_dump(self.spec, allow_unicode=True, sort_keys=False)
        )
        return subprocess.run(
            [sys.executable, str(ROOT / "scripts/validate_docs.py")],
            cwd=self.workspace, capture_output=True, text=True, timeout=20,
        )

    def assert_rejected(self):
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("AssertionError", result.stderr)

    def test_current_document_declares_unbounded_closures(self):
        policy = self.spec["x-booking-policy"]
        self.assertIn("maxClosureMinutes", policy)
        self.assertIsNone(policy["maxClosureMinutes"])
        result = self.run_validator()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(json.loads(result.stdout)["operations"], 21)

    def test_explicit_null_is_accepted_without_changing_booking_policy(self):
        self.spec["x-booking-policy"]["maxClosureMinutes"] = None
        result = self.run_validator()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(json.loads(result.stdout)["contract_cases"], 16)

    def test_old_thirty_day_limit_is_rejected(self):
        self.spec["x-booking-policy"]["maxClosureMinutes"] = 43200
        self.assert_rejected()

    def test_zero_and_other_unbounded_sentinels_are_rejected(self):
        for value in (0, -1, False, "null", "", []):
            with self.subTest(value=value):
                self.spec["x-booking-policy"]["maxClosureMinutes"] = value
                self.assert_rejected()

    def test_missing_closure_limit_is_rejected(self):
        self.spec["x-booking-policy"].pop("maxClosureMinutes")
        self.assert_rejected()

    def test_closure_freedom_does_not_change_booking_limits(self):
        for name, value in (("slotMinutes", 1), ("minReservationMinutes", 1),
                            ("maxReservationMinutes", 240), ("bookingWindowDays", 30)):
            with self.subTest(name=name):
                self.spec = yaml.safe_load(self.original)
                self.spec["x-booking-policy"]["maxClosureMinutes"] = None
                self.spec["x-booking-policy"][name] = value
                self.assert_rejected()


if __name__ == "__main__":
    unittest.main()
