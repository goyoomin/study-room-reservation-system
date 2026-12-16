"""격리된 임시 Compose 프로젝트로 기존 볼륨의 암호 불일치 감지를 검증한다."""

import json
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
import time
import uuid


def main():
    root = Path(__file__).resolve().parents[2]
    project = "studyroom-check-" + uuid.uuid4().hex[:12]
    environment = os.environ.copy()
    for key in ("DB_NAME", "DB_USER", "DB_PASSWORD", "DB_PORT", "COMPOSE_PROJECT_NAME"):
        environment.pop(key, None)
    with tempfile.TemporaryDirectory(prefix="studyroom-compose-") as temporary:
        temporary = Path(temporary)
        settings = temporary / "settings.env"
        override = temporary / "override.yaml"
        override.write_text("services:\n  db:\n    healthcheck:\n      interval: 1s\n      timeout: 2s\n      retries: 2\n      start_period: 1s\n")
        command = ["docker", "compose", "-p", project, "-f", str(root / "compose.yaml"),
                   "-f", str(override), "--env-file", str(settings)]

        def run(*arguments):
            result = subprocess.run(command + list(arguments), env=environment,
                                    text=True, capture_output=True, timeout=90, check=True)
            return result.stdout.strip()

        def password(value):
            settings.write_text("DB_NAME=studyroom_check\nDB_USER=studyroom_check\nDB_PORT=0\nDB_PASSWORD=" + value + "\n")
            settings.chmod(0o600)

        try:
            password(secrets.token_urlsafe(32))
            run("up", "-d", "--wait", "db")
            print("PASS: 올바른 자격증명으로 DB 준비", flush=True)
            flags = run("exec", "-T", "db", "sh", "-c",
                        'PGPASSWORD="$POSTGRES_PASSWORD" psql -w -h db -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Atqc "SHOW log_error_verbosity; SHOW log_min_error_statement; SHOW log_parameter_max_length_on_error"')
            assert flags.splitlines() == ["terse", "panic", "0"], "DB 오류 로그는 행 값/SQL/바인드 값을 포함하지 않아야 함"
            marker = "private-test-row-" + uuid.uuid4().hex
            sql = "CREATE TEMP TABLE privacy_check(value text UNIQUE); INSERT INTO privacy_check VALUES ('" + marker + "'); INSERT INTO privacy_check VALUES ('" + marker + "');"
            try:
                run("exec", "-T", "db", "sh", "-c", 'PGPASSWORD="$POSTGRES_PASSWORD" psql -w -h db -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -c "$1"', "sh", sql)
                raise AssertionError("중복 데이터 오류가 재현되지 않음")
            except subprocess.CalledProcessError:
                assert marker not in run("logs", "--no-color", "db"), "DB 로그에 입력값 노출"
            print("PASS: DB UNIQUE 오류 로그에 행 값·SQL 미노출", flush=True)
            password(secrets.token_urlsafe(32))
            run("up", "-d", "--force-recreate", "db")
            container = run("ps", "-q", "db")
            deadline = time.monotonic() + 20
            status = "starting"
            while status == "starting" and time.monotonic() < deadline:
                inspected = subprocess.run(["docker", "inspect", "--format", "{{json .State.Health}}", container],
                                           text=True, capture_output=True, timeout=10, check=True)
                status = json.loads(inspected.stdout)["Status"]
                if status == "starting":
                    time.sleep(.25)
            assert status == "unhealthy", "기존 볼륨과 암호가 다르면 unhealthy여야 함: " + status
            print("PASS: 기존 볼륨의 잘못된 암호를 unhealthy로 감지", flush=True)
        finally:
            # 무작위 이름의 이 검증 프로젝트만 정리한다. 개발용 studyroom 볼륨에는 접근하지 않는다.
            run("down", "--volumes")


if __name__ == "__main__":
    main()
