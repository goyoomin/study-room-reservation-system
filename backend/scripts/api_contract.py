"""실제 HTTP 응답을 저장소의 OpenAPI 3.1 계약과 대조한다."""
import json
from pathlib import Path

from jsonschema import Draft202012Validator, FormatChecker
from referencing import Registry
import yaml


def _reject_constant(_value):
    raise ValueError("JSON 숫자 형식 오류")


class ContractViolation(AssertionError):
    """응답 본문·값을 포함하지 않는 계약 위반."""


class ApiContract:
    def __init__(self, spec_path: Path):
        self.spec = yaml.safe_load(spec_path.read_text())
        self._seen = set()
        self._successful = set()
        self._check_local_refs(self.spec)

    @property
    def covered_operations(self):
        return frozenset(self._seen)

    @property
    def successful_operations(self):
        return frozenset(self._successful)

    def _check_local_refs(self, value):
        if isinstance(value, dict):
            if "$ref" in value and not value["$ref"].startswith("#/"):
                raise ContractViolation("외부 계약 참조는 허용하지 않습니다.")
            for child in value.values():
                self._check_local_refs(child)
        elif isinstance(value, list):
            for child in value:
                self._check_local_refs(child)

    def _resolve(self, value):
        visited = set()
        while "$ref" in value:
            reference = value["$ref"]
            if reference in visited:
                raise ContractViolation("순환 응답 참조입니다.")
            visited.add(reference)
            current = self.spec
            try:
                for part in reference[2:].split("/"):
                    current = current[part.replace("~1", "/").replace("~0", "~")]
            except (KeyError, TypeError):
                raise ContractViolation("응답 참조가 없습니다.") from None
            value = current
        return value

    def _validate(self, schema, value, context):
        root = {"components": self.spec["components"], **schema}
        try:
            error = next(Draft202012Validator(root, format_checker=FormatChecker(),
                                             registry=Registry()).iter_errors(value), None)
        except Exception:
            raise ContractViolation(context + ": 응답 스키마 해석 실패") from None
        if error is not None:
            # jsonschema의 message/instance/repr에는 응답의 민감값이 포함될 수 있다.
            raise ContractViolation(context + ": 응답 스키마 위반")

    def check(self, method, template, status, headers, body):
        method = method.lower()
        operation = self.spec["paths"].get(template, {}).get(method)
        if operation is None:
            raise ContractViolation("명세에 없는 operation입니다.")
        context = operation["operationId"] + " HTTP " + str(status)
        response = operation["responses"].get(str(status))
        if response is None:
            raise ContractViolation(context + ": 명세에 없는 HTTP 상태")
        response = self._resolve(response)
        headers = {key.lower(): value for key, value in headers.items()}
        for name, definition in response.get("headers", {}).items():
            definition = self._resolve(definition)
            if name.lower() in headers:
                self._validate(definition["schema"], headers[name.lower()], context)
            elif definition.get("required"):
                raise ContractViolation(context + ": 필수 응답 헤더 누락")
        if status == 204 or "content" not in response:
            if body:
                raise ContractViolation(context + ": 본문 없는 응답에 데이터 포함")
            data = None
        else:
            media_type = headers.get("content-type", "").split(";", 1)[0].strip().lower()
            definition = response["content"].get(media_type)
            if definition is None:
                raise ContractViolation(context + ": 명세에 없는 응답 매체")
            try:
                data = json.loads(body.decode("utf-8"), parse_constant=_reject_constant)
            except (ValueError, UnicodeError):
                raise ContractViolation(context + ": JSON 응답 형식 오류") from None
            self._validate(definition["schema"], data, context)
            if media_type == "application/problem+json":
                code = data.get("code")
                if code not in operation["x-error-codes"]:
                    raise ContractViolation(context + ": operation에 없는 오류 코드")
                if self.spec["x-error-codes"][code]["httpStatus"] != status:
                    raise ContractViolation(context + ": 오류 코드와 HTTP 상태 불일치")
        self._seen.add((method, template))
        if 200 <= status < 300:
            self._successful.add((method, template))
        return data
