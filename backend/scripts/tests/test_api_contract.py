"""OpenAPI 응답 선택과 안전한 실패 경계를 검사한다. 외부 서버/DB는 사용하지 않는다."""
import json
from pathlib import Path
import sys
import tempfile
import unittest
import yaml

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from api_contract import ApiContract, ContractViolation

ROOT = Path(__file__).resolve().parents[3]


class ApiContractTests(unittest.TestCase):
    def setUp(self):
        self.contract = ApiContract(ROOT / "docs/api.yaml")
        self.member = {"id": "9007199254740993", "name": "가상회원", "email": "fake@example.test",
                       "role": "USER", "createdAt": "2026-12-16T10:00:00+09:00",
                       "updatedAt": "2026-12-16T01:00:00Z"}

    def check(self, method, path, status, payload, content_type="application/json"):
        return self.contract.check(method, path, status, {"Content-Type": content_type},
                                   json.dumps(payload).encode())

    def problem(self, status=401, code="AUTHENTICATION_REQUIRED"):
        return {"type": "about:blank", "title": "오류", "status": status, "detail": "요청 실패",
                "instance": "/api/v1/auth/me", "code": code, "message": "요청 실패",
                "fieldErrors": [], "traceId": "fake-trace"}

    def test_room_page_success_and_coverage(self):
        payload = {"content": [], "page": 0, "size": 20, "totalElements": 0}
        self.assertEqual(payload, self.check("GET", "/api/v1/rooms", 200, payload))
        self.assertEqual(frozenset({("get", "/api/v1/rooms")}), self.contract.covered_operations)

    def test_ref_selects_member_schema_and_big_id_is_preserved(self):
        self.assertEqual(self.member, self.check("POST", "/api/v1/auth/signup", 201, self.member))

    def test_content_type_is_case_insensitive_and_allows_parameters(self):
        self.check("GET", "/api/v1/auth/me", 200, self.member, "Application/JSON; charset=UTF-8")

    def test_documented_problem_accepts_safe_extension(self):
        data = {**self.problem(), "safeExtension": "가상 확장"}
        self.assertEqual(data, self.check("GET", "/api/v1/auth/me", 401, data, "application/problem+json"))

    def test_undocumented_operation_is_rejected(self):
        with self.assertRaises(ContractViolation):
            self.check("PATCH", "/api/v1/auth/me", 200, self.member)

    def test_undocumented_status_cannot_substitute_success(self):
        with self.assertRaises(ContractViolation):
            self.check("GET", "/api/v1/auth/me", 203, self.member)

    def test_wrong_media_type_is_rejected(self):
        with self.assertRaises(ContractViolation):
            self.check("GET", "/api/v1/auth/me", 200, self.member, "text/plain")

    def test_missing_content_type_is_rejected(self):
        with self.assertRaises(ContractViolation):
            self.contract.check("get", "/api/v1/auth/me", 200, {}, json.dumps(self.member).encode())

    def test_numeric_big_id_is_rejected(self):
        with self.assertRaises(ContractViolation):
            self.check("POST", "/api/v1/auth/signup", 201, {**self.member, "id": 9007199254740993})

    def test_timestamp_without_offset_is_rejected(self):
        with self.assertRaises(ContractViolation):
            self.check("GET", "/api/v1/auth/me", 200, {**self.member, "createdAt": "2026-12-16T10:00:00"})

    def test_missing_problem_type_is_rejected(self):
        data = self.problem(); del data["type"]
        with self.assertRaises(ContractViolation):
            self.check("GET", "/api/v1/auth/me", 401, data, "application/problem+json")

    def test_operation_specific_error_code_is_checked(self):
        with self.assertRaises(ContractViolation):
            self.check("POST", "/api/v1/auth/signup", 403,
                       self.problem(403, "ACCESS_DENIED"), "application/problem+json")

    def test_http_status_must_match_problem_status(self):
        with self.assertRaises(ContractViolation):
            self.check("GET", "/api/v1/auth/me", 401,
                       self.problem(403, "ACCESS_DENIED"), "application/problem+json")

    def test_no_content_means_empty_bytes(self):
        self.assertIsNone(self.contract.check("post", "/api/v1/auth/logout", 204, {}, b""))
        with self.assertRaises(ContractViolation):
            self.contract.check("post", "/api/v1/auth/logout", 204, {}, b" ")

    def test_failure_does_not_count_toward_coverage(self):
        with self.assertRaises(ContractViolation):
            self.check("GET", "/api/v1/rooms", 200, {"content": []})
        self.assertEqual(frozenset(), self.contract.covered_operations)

    def test_validation_error_does_not_print_response_secret(self):
        marker = "private-session-marker-do-not-print"
        with self.assertRaises(ContractViolation) as caught:
            self.check("GET", "/api/v1/auth/me", 200, {**self.member, "role": marker})
        self.assertNotIn(marker, str(caught.exception))
        self.assertNotIn("fake@example.test", str(caught.exception))

    def test_invalid_json_error_does_not_print_input(self):
        marker = b"private-invalid-json-password"
        with self.assertRaises(ContractViolation) as caught:
            self.contract.check("get", "/api/v1/auth/me", 200,
                                {"Content-Type": "application/json"}, marker)
        self.assertNotIn(marker.decode(), str(caught.exception))

    def test_non_json_numeric_constants_are_rejected(self):
        for constant in ("NaN", "Infinity", "-Infinity"):
            with self.subTest(constant=constant), self.assertRaises(ContractViolation):
                raw = json.dumps(self.problem())[:-1] + ', "safeExtension": ' + constant + '}'
                self.contract.check("get", "/api/v1/auth/me", 401,
                                    {"Content-Type": "application/problem+json"}, raw.encode())

    def test_json_bytes_must_be_utf8(self):
        with self.assertRaises(ContractViolation):
            self.contract.check("get", "/api/v1/auth/me", 200,
                                {"Content-Type": "application/json"}, json.dumps(self.member).encode("utf-16"))

    def test_present_header_uses_declared_header_schema(self):
        with self.assertRaises(ContractViolation):
            self.contract.check("post", "/api/v1/auth/login", 429,
                                {"Content-Type": "application/problem+json", "Retry-After": "not-seconds"},
                                json.dumps(self.problem(429, "RATE_LIMIT_EXCEEDED")).encode())

    def test_remote_ref_is_rejected_without_retrieval(self):
        spec = yaml.safe_load((ROOT / "docs/api.yaml").read_text())
        spec["components"]["schemas"]["Member"] = {"$ref": "https://example.invalid/private-marker"}
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "api.yaml"; path.write_text(yaml.safe_dump(spec))
            with self.assertRaises(ContractViolation) as caught:
                ApiContract(path)
        self.assertNotIn("private-marker", str(caught.exception))


if __name__ == "__main__":
    unittest.main()
