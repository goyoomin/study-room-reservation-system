"""CI가 실패한 HTTP 진단도 그대로 보고하고 응답 비밀값은 출력하지 않는 경계."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / "report_db_outage.py"


class OutageReportTests(unittest.TestCase):
    def execute(self, text):
        with tempfile.TemporaryDirectory() as directory:
            report = Path(directory) / "outage.jsonl"
            if text is not None:
                report.write_text(text)
            return subprocess.run([sys.executable, str(SCRIPT), "--report", str(report)],
                                  capture_output=True, text=True, timeout=10)

    def records(self, first=503, second=503):
        return "\n".join(json.dumps({"phase": phase, "status": status, "code": code})
                         for phase, status, code in [("stopped", first, "SERVICE_TEMPORARILY_UNAVAILABLE"),
                                                     ("evicted", second, "AUTHENTICATION_REQUIRED" if second == 401
                                                      else "SERVICE_TEMPORARILY_UNAVAILABLE")])

    def test_reports_both_connection_states(self):
        result = self.execute(self.records())
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("phase=stopped status=503 code=SERVICE_TEMPORARILY_UNAVAILABLE", result.stdout)
        self.assertIn("phase=evicted status=503 code=SERVICE_TEMPORARILY_UNAVAILABLE", result.stdout)
        self.assertEqual(2, len(result.stdout.splitlines()))

    def test_preserves_failure_status_instead_of_rewriting_success(self):
        result = self.execute(self.records(500, 401))
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("phase=stopped status=500", result.stdout)
        self.assertIn("phase=evicted status=401 code=AUTHENTICATION_REQUIRED", result.stdout)
        self.assertNotIn("status=503", result.stdout)

    def test_rejects_untrusted_values_without_echoing_them(self):
        fixtures = ["private-canary", '{"phase":"private-canary"}',
                    self.records().replace('"status": 503', '"status": true'),
                    self.records().replace('"status": 503', '"status": 503.0'),
                    self.records().replace('"status": 503', '"status": 700'),
                    self.records().replace('"code": "SERVICE_TEMPORARILY_UNAVAILABLE"',
                                           '"code": "private-canary"'),
                    self.records().replace('"phase": "evicted"',
                                           '"phase": "evicted", "password": "private-canary"')]
        for raw in fixtures:
            with self.subTest(raw=raw):
                result = self.execute(raw)
                self.assertEqual(1, result.returncode)
                self.assertNotIn("private-canary", result.stdout + result.stderr)
                self.assertNotIn("DB_OUTAGE phase=", result.stdout)

    def test_incomplete_or_duplicate_phases_are_not_complete_evidence(self):
        for raw in ["", self.records().splitlines()[0], self.records().replace('"evicted"', '"stopped"')]:
            with self.subTest(raw=raw):
                result = self.execute(raw)
                self.assertEqual(1, result.returncode)
                self.assertNotIn("DB_OUTAGE phase=", result.stdout)

    def test_oversized_report_is_rejected_without_printing_content(self):
        result = self.execute(" " * 5000 + self.records())
        self.assertEqual(1, result.returncode)
        self.assertNotIn("DB_OUTAGE phase=", result.stdout)

    def test_missing_report_is_not_reported_as_passing(self):
        result = self.execute(None)
        self.assertEqual(1, result.returncode)
        self.assertIn("NOT RUN", result.stderr)


if __name__ == "__main__":
    unittest.main()
