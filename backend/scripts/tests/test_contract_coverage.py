"""오류 응답만으로 구현 완료를 판정하지 않는 operation 수용 경계."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from api_contract import ApiContract, ContractViolation
from verify_api_contract import IMPLEMENTED, PLANNED

ROOT = Path(__file__).resolve().parents[3]


class ContractCoverageTests(unittest.TestCase):
    def setUp(self):
        self.contract = ApiContract(ROOT / "docs/api.yaml")

    def test_every_current_operation_requires_a_real_success(self):
        documented = {(method, path) for path, methods in self.contract.spec["paths"].items()
                      for method in methods if method in {"get", "post", "patch", "delete"}}
        self.assertEqual(20, len(documented))
        self.assertEqual(documented, IMPLEMENTED)
        self.assertEqual(frozenset(), PLANNED)

    def test_valid_error_does_not_substitute_for_success(self):
        path = "/api/v1/reservations/me"
        payload = {"type": "about:blank", "title": "오류", "status": 401, "detail": "요청 실패",
                   "instance": path, "code": "AUTHENTICATION_REQUIRED", "message": "요청 실패",
                   "fieldErrors": [], "traceId": "fake-trace"}
        self.contract.check("get", path, 401, {"Content-Type": "application/problem+json"},
                            json.dumps(payload).encode())
        self.assertEqual(frozenset({("get", path)}), self.contract.covered_operations)
        self.assertEqual(frozenset(), self.contract.successful_operations)
        page = {"content": [], "page": 0, "size": 20, "totalElements": 0}
        self.contract.check("get", path, 200, {"Content-Type": "application/json"},
                            json.dumps(page).encode())
        self.assertEqual(frozenset({("get", path)}), self.contract.successful_operations)

    def test_204_counts_only_after_empty_body_is_verified(self):
        path = "/api/v1/admin/closures/{closureId}"
        with self.assertRaises(ContractViolation):
            self.contract.check("delete", path, 204, {}, b"unexpected")
        self.assertEqual(frozenset(), self.contract.successful_operations)
        self.contract.check("delete", path, 204, {}, b"")
        self.assertEqual(frozenset({("delete", path)}), self.contract.successful_operations)


if __name__ == "__main__":
    unittest.main()
