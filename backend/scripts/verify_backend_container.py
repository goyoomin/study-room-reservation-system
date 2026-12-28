"""무작위 Compose 프로젝트에서 실행 이미지·세션·예약·장애 복구를 검사한다."""
import hashlib
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
import time
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

from compose_cleanup import cleanup_compose_test

ROOT = Path(__file__).resolve().parents[2]


class Client:
    def __init__(self, base):
        self.base = base
        self.http = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

    def request(self, path, status=200, body=None, method="GET", csrf=False):
        headers = {"Content-Type": "application/json"}
        if csrf:
            token = self.request("/auth/csrf")
            headers[token["headerName"]] = token["token"]
        request = urllib.request.Request(self.base + "/api/v1" + path,
                                         data=None if body is None else json.dumps(body).encode(),
                                         headers=headers, method=method)
        try:
            response = self.http.open(request, timeout=5)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            data = response.read()
            assert response.status == status, f"{method} {path}: 기대 {status}, 실제 {response.status}"
            return json.loads(data) if data else None


def wait_for(check, description, timeout=75):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if check():
            return
        time.sleep(.5)
    raise AssertionError(description + " 시간 초과")


def main():
    jar = ROOT / "backend/build/libs/studyroom-backend-0.1.0.jar"
    if not jar.is_file():
        raise RuntimeError("먼저 Gradle test bootJar를 실행해 주세요.")
    nonce = uuid.uuid4().hex[:12]
    project = "studyroom-app-check-" + nonce
    image = "studyroom-backend-check:" + nonce
    env = {key: value for key, value in os.environ.items()
           if not key.startswith(("SPRING_", "SERVER_", "DB_", "STUDYROOM_", "POSTGRES_", "COMPOSE_"))
           and key not in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "JAVA_OPTS",
                           "SESSION_COOKIE_SECURE", "BACKEND_IMAGE")}
    logs = ROOT / "backend/build/tmp/container-check"
    logs.mkdir(parents=True, exist_ok=True)
    log_path = logs / (nonce + ".log")
    passwords = [secrets.token_urlsafe(32) for _ in range(4)]
    passwords[2:] = ["Aa1!" + value for value in passwords[2:]]
    password, wrong_password, user_password, admin_password = passwords
    with tempfile.TemporaryDirectory(prefix="container-", dir=logs) as temporary:
        temporary = Path(temporary)
        settings = temporary / "settings.env"
        settings.write_text(f"DB_NAME=studyroom_check\nDB_USER=studyroom_check\nDB_PASSWORD={password}\nDB_PORT=0\nSERVER_PORT=0\nBACKEND_IMAGE={image}\nSESSION_COOKIE_SECURE=false\n")
        settings.chmod(0o600)
        override = temporary / "wrong-password.yaml"
        override.write_text("services:\n  backend:\n    environment:\n      DB_PASSWORD: $" + "{CHECK_WRONG_PASSWORD:?required}\n")
        override.chmod(0o600)
        command = ["docker", "compose", "-p", project, "-f", str(ROOT / "compose.yaml"),
                   "--env-file", str(settings)]
        with log_path.open("w") as log:
            log_path.chmod(0o600)

            def run(args, *, extra_env=None, timeout=120, check=True):
                result = subprocess.run(args, env={**env, **(extra_env or {})},
                                        text=True, capture_output=True, timeout=timeout)
                text = result.stdout + result.stderr
                for value in passwords:
                    text = text.replace(value, "[REDACTED]")
                log.write(text + "\n"); log.flush()
                if check and result.returncode:
                    raise RuntimeError(f"명령 실패({result.returncode}): {args[0]} — 비공개 검사 로그 참조")
                return result

            def compose(*args, **kwargs):
                return run(command + list(args), **kwargs).stdout.strip()

            def inspect(container, template):
                return json.loads(run(["docker", "inspect", "--format", template, container]).stdout)

            def database(sql):
                return compose("exec", "-T", "db", "psql", "-U", "studyroom_check", "-d", "studyroom_check",
                               "-At", "-v", "ON_ERROR_STOP=1", "-c", sql)

            def passed(message):
                print("PASS: " + message, flush=True)

            built = False
            try:
                run(["docker", "build", "-t", image, str(ROOT / "backend")], timeout=240)
                built = True
                probe = run(["docker", "run", "--rm", "--entrypoint", "sh", image, "-c",
                             'test "$(id -u)" = 10001 && java -version && command -v curl && sha256sum /app/application.jar'])
                assert "21.0." in probe.stderr
                assert hashlib.sha256(jar.read_bytes()).hexdigest() in probe.stdout
                passed("비루트 UID·Java 21·curl·호스트와 동일 JAR")

                compose("up", "-d", "--wait")
                assert compose("ps", "--services") == "db", "기본 실행은 DB만 시작해야 함"
                compose("--profile", "app", "up", "-d", "--wait", "backend")
                backend = compose("ps", "-q", "backend")
                port = compose("port", "backend", "8090")
                assert port.startswith("127.0.0.1:"), "호스트 공개 주소는 loopback"
                base = "http://" + port
                anonymous = Client(base)
                assert anonymous.request("/ops/health")["status"] == "UP"
                assert database("SELECT count(*) FROM flyway_schema_history WHERE success") == "5"
                assert database("SELECT count(*) FROM flyway_schema_history WHERE success AND version='005'") == "1"
                passed("기본 DB 전용 실행·app 프로필·실제 health·Flyway 4건")

                host = inspect(backend, "{{json .HostConfig}}")
                assert host["ReadonlyRootfs"] and host["CapDrop"] == ["ALL"]
                assert any("no-new-privileges" in flag for flag in host["SecurityOpt"])
                assert host["Memory"] == 1024 ** 3 and host["PidsLimit"] == 256 and "/tmp" in host["Tmpfs"]
                writable = run(["docker", "exec", backend, "sh", "-c",
                                "touch /tmp/container-check && rm /tmp/container-check && ! touch /app/forbidden-check"])
                assert "Read-only file system" in writable.stderr
                assert run(["docker", "exec", backend, "cat", "/proc/1/comm"]).stdout.strip() == "java"
                passed("읽기 전용 루트·tmpfs 쓰기·cap 제거·권한 상승 금지·자원 제한·PID1 Java")

                anonymous.request("/rooms")
                anonymous.request("/reservations", 401, {}, "POST", csrf=True)
                member = Client(base)
                member.request("/auth/signup", 403, {}, "POST")
                email = "container-" + nonce + "@example.test"
                created = member.request("/auth/signup", 201, {
                    "name": "가상회원", "email": email, "password": user_password,
                    "passwordConfirmation": user_password}, "POST", csrf=True)
                member.request("/auth/login", body={"email": email, "password": user_password}, method="POST", csrf=True)
                assert member.request("/auth/me")["id"] == created["id"]
                member.request("/admin/reservations", 403)
                operator_env = {"STUDYROOM_ADMIN_EMAIL": "operator-" + nonce + "@example.test",
                                "STUDYROOM_ADMIN_NAME": "가상운영자", "STUDYROOM_ADMIN_PASSWORD": admin_password}
                args = ["exec", "-T"]
                for key in operator_env:
                    args.extend(["-e", key])
                args += ["backend", "java", "-Dloader.main=com.studyroom.auth.AccountAdminCommand",
                         "-cp", "/app/application.jar", "org.springframework.boot.loader.launch.PropertiesLauncher",
                         "bootstrap-admin"]
                assert "완료" in compose(*args, extra_env=operator_env)
                operator = Client(base)
                operator.request("/auth/login", body={"email": operator_env["STUDYROOM_ADMIN_EMAIL"],
                                                      "password": admin_password}, method="POST", csrf=True)
                operator.request("/admin/reservations")
                passed("익명·USER·ADMIN 경계·가입/세션/CSRF·일회성 운영자 명령")

                database("INSERT INTO rooms(name,location,capacity,status) VALUES ('컨테이너 검증룸','가상 시설',4,'ACTIVE')")
                room_id = database("SELECT id FROM rooms WHERE name='컨테이너 검증룸'")
                detail = anonymous.request("/rooms/" + room_id)
                today = datetime.fromisoformat(detail["serverNow"].replace("Z", "+00:00")).astimezone(ZoneInfo("Asia/Seoul")).date()
                tomorrow = today + timedelta(days=1)
                booking = {"roomId": room_id, "startAt": f"{tomorrow}T10:00:00+09:00",
                           "endAt": f"{tomorrow}T11:00:00+09:00", "attendeeCount": 2}
                reservation = member.request("/reservations", 201, booking, "POST", csrf=True)
                assert isinstance(reservation["id"], str) and reservation["roomId"] == room_id
                conflict = member.request("/reservations", 409, booking, "POST", csrf=True)
                assert conflict["code"] == "RESERVATION_CONFLICT"
                assert database("SELECT count(*) FROM reservations WHERE status='ACTIVE' AND member_id=" + created["id"]) == "1"
                passed("HTTP 예약 201·문자열 ID·중복 409·최종 DB 1건")

                compose("stop", "db")
                anonymous.request("/ops/health", 503)
                wait_for(lambda: inspect(backend, "{{json .State.Health.Status}}") == "unhealthy", "DB 장애 health", timeout=80)
                compose("start", "--wait", "db")
                wait_for(lambda: inspect(backend, "{{json .State.Health.Status}}") == "healthy", "DB 복구 health")
                assert anonymous.request("/ops/health")["status"] == "UP"
                passed("실제 DB 중지 시 HTTP 503/unhealthy·복구 후 200/healthy")

                compose("restart", "--no-deps", "backend")
                # 임시 포트 0은 Docker 재시작 시 재할당될 수 있다. 기존 쿠키는 그대로 검증한다.
                base = "http://" + compose("port", "backend", "8090")
                member.base = base
                def started():
                    try:
                        return Client(base).request("/ops/health")["status"] == "UP"
                    except (OSError, TimeoutError, AssertionError):
                        return False
                wait_for(started, "백엔드 재기동")
                member.request("/auth/me", 401)
                assert database("SELECT count(*) FROM reservations WHERE status='ACTIVE'") == "1"
                assert database("SELECT count(*) FROM flyway_schema_history WHERE success") == "5"
                assert database("SELECT count(*) FROM flyway_schema_history WHERE success AND version='005'") == "1"
                passed("백엔드 재시작 후 예약/마이그레이션 보존·기존 메모리 세션 무효화")

                bad = command[:]
                bad[bad.index("--env-file"):bad.index("--env-file")] = ["-f", str(override)]
                run(bad + ["--profile", "app", "up", "-d", "--no-deps", "--force-recreate", "backend"],
                    extra_env={"CHECK_WRONG_PASSWORD": wrong_password})
                failed = compose("ps", "-aq", "backend")
                wait_for(lambda: not inspect(failed, "{{json .State.Running}}"), "잘못된 암호 기동 실패")
                state = inspect(failed, "{{json .State}}")
                assert state["ExitCode"] != 0 and state["Health"]["Status"] != "healthy"
                raw_logs = compose("logs", "--no-color", "backend")
                assert all(value not in raw_logs for value in passwords), "로그에 비밀값 노출"
                compose("--profile", "app", "up", "-d", "--no-deps", "--force-recreate", "--wait", "backend")
                assert database("SELECT count(*) FROM reservations WHERE status='ACTIVE'") == "1"
                passed("잘못된 DB 암호 기동 실패·로그 비밀값 미노출·설정 복구 후 데이터 보존")
            finally:
                # 이 호출의 UUID 프로젝트만 정리한다. 기존 studyroom 프로젝트/볼륨은 보존한다.
                assert project == "studyroom-app-check-" + nonce
                cleanup_compose_test(command, project, image if built else None, env=env)
    print("8개 실제 컨테이너 검사 통과·임시 프로젝트/볼륨/이미지 정리 완료", flush=True)


if __name__ == "__main__":
    main()
