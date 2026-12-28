"""자기 임시 PostgreSQL/JAR만 사용하여 실제 API와 OpenAPI 응답 계약을 검사한다."""
from datetime import datetime, timedelta
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import signal
import socket
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from zoneinfo import ZoneInfo

import yaml
from api_contract import ApiContract, ContractViolation
from management_contract import verify_management_contract

ROOT = Path(__file__).resolve().parents[2]
IMPLEMENTED = frozenset({
    ("get", "/api/v1/auth/csrf"), ("post", "/api/v1/auth/signup"),
    ("post", "/api/v1/auth/login"), ("post", "/api/v1/auth/logout"), ("get", "/api/v1/auth/me"),
    ("get", "/api/v1/rooms"), ("get", "/api/v1/rooms/{roomId}"),
    ("get", "/api/v1/rooms/{roomId}/availability"), ("post", "/api/v1/reservations"),
    ("get", "/api/v1/admin/reservations"),
    ("get", "/api/v1/reservations/me"), ("get", "/api/v1/reservations/{reservationId}"),
    ("delete", "/api/v1/reservations/{reservationId}"),
    ("patch", "/api/v1/reservations/{reservationId}/extension"),
    ("get", "/api/v1/admin/rooms"), ("post", "/api/v1/admin/rooms"),
    ("patch", "/api/v1/admin/rooms/{roomId}"), ("patch", "/api/v1/admin/rooms/{roomId}/status"),
    ("get", "/api/v1/admin/closures"), ("post", "/api/v1/admin/closures"),
    ("delete", "/api/v1/admin/closures/{closureId}"),
})
PLANNED = frozenset()


def free_port():
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        return listener.getsockname()[1]


def run(args, **kwargs):
    result = subprocess.run(args, text=True, capture_output=True, timeout=90, **kwargs)
    if result.returncode:
        # CalledProcessError에 명령 입력/출력을 붙여 전달하지 않는다.
        raise RuntimeError("격리된 검사 명령이 실패했습니다. 비공개 서버 로그와 Docker 상태를 확인해 주세요.")
    return result.stdout.strip()


def _interrupted(signum, _frame):
    # SIGTERM도 finally를 거쳐 자기 자원을 정리한 뒤 일반 Unix 종료코드로 끝낸다.
    raise SystemExit(128 + signum)


def _stop_server(server):
    if server is None:
        return
    if server.poll() is None:
        try:
            os.killpg(server.pid, signal.SIGTERM)
        except ProcessLookupError:
            pass
    try:
        server.wait(timeout=10)
    except subprocess.TimeoutExpired:
        try:
            os.killpg(server.pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
        server.wait(timeout=5)


class _RejectRedirects(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, response, code, message, headers, new_url):
        # 원래 API의 3xx를 뒤의 200으로 바꾸거나 다른 대상에 접속하지 않는다.
        return None


class Client:
    def __init__(self, base, contract, secret_values):
        self.base, self.contract, self.secrets = base, contract, secret_values
        self.response_count = 0
        self.http = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()), _RejectRedirects())

    def request(self, method, template, status, *, path=None, body=None, csrf=False, code=None):
        headers = {"Content-Type": "application/json"}
        if csrf:
            token = self.request("get", "/api/v1/auth/csrf", 200)
            headers[token["headerName"]] = token["token"]
        target = path or template
        request = urllib.request.Request(self.base + target, method=method.upper(), headers=headers,
                                         data=None if body is None else json.dumps(body).encode())
        try:
            response = self.http.open(request, timeout=6)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            raw = response.read()
            if response.status != status:
                raise ContractViolation("기대한 HTTP 상태와 실제 상태가 다릅니다: " + template)
            if any(value.encode() in raw for value in self.secrets):
                raise ContractViolation("응답에 검사 비밀값이 포함되었습니다.")
            data = self.contract.check(method, template, response.status, dict(response.headers), raw)
            if status >= 400:
                assert data["message"] == data["detail"], "Problem 메시지/상세 불일치"
                assert data["instance"] == target.split("?", 1)[0], "Problem 경로/쿼리 제거 불일치"
                assert data["traceId"], "Problem 추적 식별자 누락"
            if status == 429:
                assert response.headers.get("Retry-After", "").isdigit(), "429 재시도 헤더 누락"
            if code is not None:
                assert data["code"] == code, "기대한 서비스 오류 코드와 실제 코드가 다릅니다: " + template
            self.response_count += 1
            return data


def main():
    jar = ROOT / "backend/build/libs/studyroom-backend-0.1.0.jar"
    if not jar.is_file():
        raise RuntimeError("먼저 Gradle test bootJar를 실행해 주세요.")
    contract = ApiContract(ROOT / "docs/api.yaml")
    documented = {(method, path) for path, methods in contract.spec["paths"].items() for method in methods}
    assert documented == IMPLEMENTED | PLANNED, "검증 operation 범위를 검토해 주세요."
    name = "studyroom-api-contract-" + uuid.uuid4().hex[:12]
    env = {key: value for key, value in os.environ.items()
           if not key.startswith(("SPRING_", "SERVER_", "DB_", "POSTGRES_", "STUDYROOM_", "E2E_", "DEV_"))
           and key not in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "JAVA_OPTS",
                           "SESSION_COOKIE_SECURE")}
    db_password = secrets.token_urlsafe(24)
    password, admin_password = ["Aa1!" + secrets.token_urlsafe(24) for _ in range(2)]
    env.update(POSTGRES_USER="contract_check", POSTGRES_DB="contract_check", POSTGRES_PASSWORD=db_password)
    db = yaml.safe_load((ROOT / "compose.yaml").read_text())["services"]["db"]
    log_dir = ROOT / "backend/build/tmp/api-contract"
    log_dir.mkdir(parents=True, exist_ok=True)
    log_path = log_dir / (uuid.uuid4().hex + ".log")
    server = None
    attempted = False
    with log_path.open("w") as log:
        log_path.chmod(0o600)
        previous_handler = signal.signal(signal.SIGTERM, _interrupted)
        print("INFO: 격리된 검사 PostgreSQL " + name, flush=True)
        try:
            attempted = True
            run(["docker", "run", "-d", "--name", name, "--label", "studyroom.test=api-contract",
                 "-p", "127.0.0.1::5432", "-e", "POSTGRES_USER", "-e", "POSTGRES_DB",
                 "-e", "POSTGRES_PASSWORD", db["image"], *db["command"]], env=env)
            deadline = time.monotonic() + 30
            while subprocess.run(["docker", "exec", name, "pg_isready", "-U", env["POSTGRES_USER"]],
                                 capture_output=True, timeout=5).returncode:
                if time.monotonic() >= deadline:
                    raise RuntimeError("검사용 DB 준비 시간 초과")
                time.sleep(.2)
            db_port = run(["docker", "port", name, "5432/tcp"], env=env).rsplit(":", 1)[1]
            server_port = free_port()
            env.update(DB_HOST="127.0.0.1", DB_PORT=db_port, DB_NAME=env["POSTGRES_DB"],
                       DB_USER=env["POSTGRES_USER"], DB_PASSWORD=db_password,
                       SERVER_PORT=str(server_port), SERVER_ADDRESS="127.0.0.1",
                       SPRING_CONFIG_LOCATION="classpath:/application.yml", SESSION_COOKIE_SECURE="false")
            server = subprocess.Popen(["java", "-jar", str(jar)], cwd=ROOT, env=env,
                                      stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
            base = f"http://127.0.0.1:{server_port}"
            health_http = urllib.request.build_opener(_RejectRedirects())
            deadline = time.monotonic() + 50
            while True:
                if server.poll() is not None:
                    raise RuntimeError("검사용 서버 기동 실패. 비공개 서버 로그를 확인해 주세요.")
                try:
                    with health_http.open(base + "/api/v1/ops/health", timeout=2) as health:
                        if health.status == 200:
                            break
                except OSError:
                    pass
                if time.monotonic() >= deadline:
                    raise RuntimeError("검사용 서버 준비 시간 초과")
                time.sleep(.2)

            def sql(value):
                return run(["docker", "exec", "-i", name, "psql", "-At", "-v", "ON_ERROR_STOP=1",
                            "-U", env["POSTGRES_USER"], "-d", env["POSTGRES_DB"]], env=env, input=value)

            private = [db_password, password, admin_password]
            anonymous = Client(base, contract, private)
            member = Client(base, contract, private)
            admin = Client(base, contract, private)
            assert anonymous.request("get", "/api/v1/rooms", 200)["totalElements"] == 0
            anonymous.request("get", "/api/v1/auth/me", 401)
            anonymous.request("get", "/api/v1/admin/reservations", 401)
            anonymous.request("post", "/api/v1/auth/signup", 403, body={})
            anonymous.request("post", "/api/v1/reservations", 401, body={}, csrf=True)

            email = "contract-" + uuid.uuid4().hex + "@example.test"
            signup = {"name": "가상회원", "email": email, "password": password, "passwordConfirmation": password}
            account = member.request("post", "/api/v1/auth/signup", 201, body=signup, csrf=True)
            member.request("post", "/api/v1/auth/signup", 409, body=signup, csrf=True)
            member.request("post", "/api/v1/auth/login", 401,
                           body={"email": email, "password": "wrong-fake-password"}, csrf=True)
            member.request("post", "/api/v1/auth/login", 200,
                           body={"email": email, "password": password}, csrf=True)
            assert member.request("get", "/api/v1/auth/me", 200)["id"] == account["id"]
            member.request("get", "/api/v1/admin/reservations", 403)

            room_id = "9007199254740993"
            sql(f"INSERT INTO rooms(id,name,location,capacity,status) OVERRIDING SYSTEM VALUE VALUES ({room_id},'계약 검증룸','가상 시설',4,'ACTIVE');")
            rooms = anonymous.request("get", "/api/v1/rooms", 200)
            assert rooms["totalElements"] == 1 and rooms["content"][0]["id"] == room_id
            anonymous.request("get", "/api/v1/rooms", 400, path="/api/v1/rooms?size=0")
            detail_template = "/api/v1/rooms/{roomId}"
            detail = anonymous.request("get", detail_template, 200, path=f"/api/v1/rooms/{room_id}")
            anonymous.request("get", detail_template, 404, path="/api/v1/rooms/9223372036854775807")
            tomorrow = (datetime.fromisoformat(detail["serverNow"].replace("Z", "+00:00"))
                        .astimezone(ZoneInfo("Asia/Seoul")).date() + timedelta(days=1))
            availability_template = "/api/v1/rooms/{roomId}/availability"
            availability_path = f"/api/v1/rooms/{room_id}/availability?date={tomorrow}"
            before = anonymous.request("get", availability_template, 200, path=availability_path)
            assert len(before["slots"]) == 26
            anonymous.request("get", availability_template, 400,
                              path=f"/api/v1/rooms/{room_id}/availability?date=invalid")
            booking = {"roomId": room_id, "startAt": f"{tomorrow}T10:00:00+09:00",
                       "endAt": f"{tomorrow}T11:00:00+09:00", "attendeeCount": 2}
            reservation = member.request("post", "/api/v1/reservations", 201, body=booking, csrf=True)
            assert reservation["memberId"] == account["id"] and reservation["roomId"] == room_id
            member.request("post", "/api/v1/reservations", 409, body=booking, csrf=True)
            member.request("post", "/api/v1/reservations", 400,
                           body={**booking, "startAt": f"{tomorrow}T09:15:00+09:00"}, csrf=True)
            after = anonymous.request("get", availability_template, 200, path=availability_path)
            assert len(after["slots"]) == 24 and "memberId" not in json.dumps(after)

            operator_email = "operator-" + uuid.uuid4().hex + "@example.test"
            command_env = {**env, "STUDYROOM_ADMIN_EMAIL": operator_email, "STUDYROOM_ADMIN_NAME": "가상운영자",
                           "STUDYROOM_ADMIN_PASSWORD": admin_password}
            output = run(["java", "-Dloader.main=com.studyroom.auth.AccountAdminCommand", "-cp", str(jar),
                          "org.springframework.boot.loader.launch.PropertiesLauncher", "bootstrap-admin"], env=command_env)
            assert "완료" in output, "검사 운영자 생성 실패"
            admin.request("post", "/api/v1/auth/login", 200,
                          body={"email": operator_email, "password": admin_password}, csrf=True)
            query = urllib.parse.urlencode({"startDate": str(tomorrow), "endDate": str(tomorrow)})
            admin_template = "/api/v1/admin/reservations"
            page = admin.request("get", admin_template, 200, path=admin_template + "?" + query)
            assert page["totalElements"] == 1 and len(page["content"]) == 1
            assert page["content"][0]["id"] == reservation["id"]
            assert "email" not in page["content"][0] and "memberEmail" not in page["content"][0]
            empty = admin.request("get", admin_template, 200, path=admin_template + "?" + query + "&page=99")
            assert empty["totalElements"] == 1 and empty["content"] == []
            admin.request("get", admin_template, 400, path=admin_template + "?size=101")
            verify_management_contract(anonymous, member, admin, sql, account=account,
                                       reservation=reservation, room_id=room_id, tomorrow=tomorrow,
                                       availability_path=availability_path, booking=booking)
            # 기존20개회귀의 최종상태를확인한뒤 별도룸의연장을실제호출한다.
            extension_room = admin.request("post", "/api/v1/admin/rooms", 201, csrf=True,
                                           body={"name": "연장검증-" + uuid.uuid4().hex[:12], "location": "가상시설", "capacity": 4, "description": None, "status": "ACTIVE"})
            extension_booking = member.request("post", "/api/v1/reservations", 201, csrf=True,
                                               body={"roomId": extension_room["id"], "startAt": f"{tomorrow}T15:00:00+09:00", "endAt": f"{tomorrow}T16:00:00+09:00", "attendeeCount": 2})
            assert extension_booking["originalEndAt"] == extension_booking["endAt"]
            extension_template = "/api/v1/reservations/{reservationId}/extension"
            extension_path = "/api/v1/reservations/" + extension_booking["id"] + "/extension"
            extension_body = {"endAt": f"{tomorrow}T16:30:00+09:00"}
            anonymous.request("patch", extension_template, 401, path=extension_path, body=extension_body, csrf=True, code="AUTHENTICATION_REQUIRED")
            member.request("patch", extension_template, 403, path=extension_path, body=extension_body, code="CSRF_INVALID")
            admin.request("patch", extension_template, 404, path=extension_path, body=extension_body, csrf=True, code="RESERVATION_NOT_FOUND")
            extended = member.request("patch", extension_template, 200, path=extension_path, body=extension_body, csrf=True)
            assert extended["originalEndAt"] == extension_booking["endAt"]
            repeated = member.request("patch", extension_template, 200, path=extension_path, body=extension_body, csrf=True)
            assert repeated["updatedAt"] == extended["updatedAt"]
            extended = member.request("patch", extension_template, 200, path=extension_path, body={"endAt": f"{tomorrow}T17:00:00+09:00"}, csrf=True)
            assert extended["originalEndAt"] == extension_booking["endAt"]
            member.request("patch", extension_template, 400, path=extension_path, body={"endAt": f"{tomorrow}T17:30:00+09:00"}, csrf=True, code="INVALID_RESERVATION_EXTENSION")
            assert sql("SELECT count(*) FROM audit_logs WHERE action='RESERVATION_EXTENDED' AND resource_id=" + extension_booking["id"] + ";") == "2"
            assert sql("SELECT original_end_at < end_at FROM reservations WHERE id=" + extension_booking["id"] + ";") == "t"
            extension_detail = member.request("get", "/api/v1/reservations/{reservationId}", 200, path="/api/v1/reservations/" + extension_booking["id"])
            assert extension_detail["endAt"] == extended["endAt"] and extension_detail["originalEndAt"] == extension_booking["endAt"]
            member.request("delete", "/api/v1/reservations/{reservationId}", 204, path="/api/v1/reservations/" + extension_booking["id"], csrf=True)
            print("PASS: 연장 API21번째 실제200·30+30 누적·원본종료보존·반복200/감사2·인증/CSRF/타인404·초과400·조회/취소", flush=True)
            member.request("post", "/api/v1/auth/logout", 204, csrf=True)
            member.request("get", "/api/v1/auth/me", 401)
            limited_email = "limit-" + uuid.uuid4().hex + "@example.test"
            for _ in range(5):
                anonymous.request("post", "/api/v1/auth/login", 401,
                                  body={"email": limited_email, "password": "wrong-fake-password"}, csrf=True)
            anonymous.request("post", "/api/v1/auth/login", 429,
                              body={"email": limited_email, "password": "wrong-fake-password"}, csrf=True)
            assert sql("SELECT count(*) FROM reservations WHERE status='ACTIVE';") == "1"
            assert sql("SELECT count(*) FROM reservations WHERE member_id=" + account["id"] + ";") == "3"
            assert sql("SELECT count(*) FROM reservations WHERE status='CANCELLED';") == "2"
            run(["docker", "stop", name], env=env)
            anonymous.request("get", "/api/v1/rooms", 503)
            assert contract.covered_operations == IMPLEMENTED, "실제 operation 검증 누락"
            assert contract.successful_operations == IMPLEMENTED, "성공 응답을 검증하지 않은 operation 존재"
            count = sum(client.response_count for client in (anonymous, member, admin))
            print(f"PASS: 실제 API {len(IMPLEMENTED)} operation / HTTP 응답 계약 {count}건", flush=True)
            print("PASS: 예약 최종 DB ACTIVE1·CANCELLED2·회원 소유3·기존20개회귀+새연장1건취소·실패/반복추가갱신없음", flush=True)
            print(f"PASS: 모든{len(IMPLEMENTED)}개 operation의 성공 응답 계약 검증·미구현 operation0", flush=True)
        finally:
            try:
                try:
                    _stop_server(server)
                finally:
                    if attempted:
                        assert name.startswith("studyroom-api-contract-")
                        # 부분 생성 실패도 포함해 이 호출이 만든 UUID 자원만 정리한다.
                        remaining = run(["docker", "ps", "-aq", "--filter", "name=^/" + name + "$"], env=env)
                        if remaining:
                            run(["docker", "rm", "-f", "-v", name], env=env)
                        print("PASS: 자기 임시 서버·PostgreSQL 컨테이너/익명 볼륨 정리", flush=True)
            finally:
                signal.signal(signal.SIGTERM, previous_handler)


if __name__ == "__main__":
    main()
