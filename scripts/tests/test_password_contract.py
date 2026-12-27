"""실제 OpenAPI 가입/로그인 요청 검증으로 비밀번호 정책을 대조한다."""
from pathlib import Path
import unittest
import yaml
from jsonschema import Draft202012Validator

ROOT = Path(__file__).resolve().parents[2]
SPEC = yaml.safe_load((ROOT / "docs/api.yaml").read_text())


def errors(name, body):
    schema = {"$ref": "#/components/schemas/" + name, "components": SPEC["components"]}
    return list(Draft202012Validator(schema).iter_errors(body))


def signup(value):
    return {"name": "가상회원", "email": "member@example.test", "password": value, "passwordConfirmation": value}


class PasswordContractTests(unittest.TestCase):
    def test_each_three_kind_combination_is_accepted_at_eight_characters(self):
        for value in ["Abcdef12", "Abcdef!@", "abcdef1!", "ABCDEF1!", "Abcd12!@"]:
            with self.subTest(value=value):
                self.assertEqual(errors("SignupRequest", signup(value)), [])

    def test_long_password_with_one_or_two_kinds_is_rejected(self):
        for value in ["abcdefghijkl", "ABCDEFGHIJKL", "123456789012", "!@#$%^&*()_+",
                      "Abcdefghijkl", "abcdef123456", "ABCDEF123456", "abcdef!@#$%^", "ABCDEF!@#$%^", "123456!@#$%^"]:
            with self.subTest(value=value):
                self.assertTrue(errors("SignupRequest", signup(value)))

    def test_whitespace_and_non_ascii_are_not_an_additional_kind(self):
        for value in ["Aa            ", "Aa" + "가" * 12, "Aa" + "😀" * 10]:
            with self.subTest(value=value):
                self.assertTrue(errors("SignupRequest", signup(value)))

    def test_all_visible_ascii_symbols_count_as_third_kind(self):
        for code in range(0x21, 0x7f):
            char = chr(code)
            if char.isalnum():
                continue
            with self.subTest(code=code):
                self.assertEqual(errors("SignupRequest", signup("Abcdefg" + char)), [])

    def test_minimum_is_unicode_code_points(self):
        self.assertTrue(errors("SignupRequest", signup("Abcd12!")))
        self.assertTrue(errors("SignupRequest", signup("😀😀😀Aa1")))
        self.assertEqual(errors("SignupRequest", signup("😀😀😀abcA1")), [])

    def test_confirmation_uses_the_same_new_password_contract(self):
        body = signup("Abcdef12")
        body["passwordConfirmation"] = "abcdefghijkl"
        self.assertTrue(errors("SignupRequest", body))

    def test_login_accepts_existing_low_complexity_credentials(self):
        for value in ["a", "legacy-lowercase-password", "가" * 24, " old password "]:
            with self.subTest(value=value):
                self.assertEqual(errors("LoginRequest", {"email": "member@example.test", "password": value}), [])
