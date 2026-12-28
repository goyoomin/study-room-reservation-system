"""전용 가상 PostgreSQL 두 개에서 백업·원본 중지·복원·서비스 회복을 검증한다."""
from datetime import datetime, timedelta
import json
import os
from pathlib import Path
import re
import secrets
import signal
import subprocess
import tempfile
import time
import urllib.request
import uuid
from zoneinfo import ZoneInfo

import yaml
from api_contract import ApiContract
from recovery_archive import write_archive
from verify_api_contract import Client, ROOT, _RejectRedirects, _interrupted, _stop_server, free_port, run


def normalize_constraint_casts(value):
    # PG17는 dump의 varchar[]→text[]를 재파싱하면서 각 원소의 cast로 푼다.
    # 두 고정 상태 문자열의 값·조건·검증 여부는 그대로 보존한다.
    return re.sub(r"\(ARRAY\['([A-Z]+)'::character varying, '([A-Z]+)'::character varying\]\)::text\[\]",
                  lambda match: "ARRAY[('" + match[1] + "'::character varying)::text, ('" + match[2] + "'::character varying)::text]", value)


def snapshot(sql):
    """정렬한 전체 public 행과 무결성 메타데이터를 메모리에서만 비교한다."""
    tables = json.loads(sql("SELECT coalesce(json_agg(tablename ORDER BY tablename),'[]') FROM pg_tables WHERE schemaname='public'"))
    sequences = json.loads(sql("SELECT coalesce(json_agg(sequencename ORDER BY sequencename),'[]') FROM pg_sequences WHERE schemaname='public'"))

    def identifier(value):
        return 'public."' + value.replace('"', '""') + '"'

    rows = {name: json.loads(sql("SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text),'[]') FROM " + identifier(name) + " t")) for name in tables}
    seq = {name: sql("SELECT last_value::text||':'||is_called::text FROM " + identifier(name)) for name in sequences}
    metadata = {
        "columns": "SELECT c.relname,a.attnum,a.attname,format_type(a.atttypid,a.atttypmod),a.attnotnull,a.attidentity,pg_get_expr(d.adbin,d.adrelid) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum WHERE n.nspname='public' AND c.relkind='r' AND a.attnum>0 AND NOT a.attisdropped ORDER BY c.relname,a.attnum",
        "constraints": "SELECT c.relname,k.conname,k.contype,k.convalidated,pg_get_constraintdef(k.oid) FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' ORDER BY c.relname,k.conname",
        "indexes": "SELECT indexname,indexdef FROM pg_indexes WHERE schemaname='public' ORDER BY indexname",
        "functions": "SELECT pg_get_functiondef(p.oid) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public' ORDER BY p.proname,pg_get_function_identity_arguments(p.oid)",
        "extensions": "SELECT extname,extversion FROM pg_extension ORDER BY extname",
        "sequence_properties": "SELECT sequencename,data_type,start_value,min_value,max_value,increment_by,cycle,cache_size FROM pg_sequences WHERE schemaname='public' ORDER BY sequencename",
    }
    result = {"rows": rows, "sequences": seq, **{key: sql(query) for key, query in metadata.items()}}
    result["constraints"] = normalize_constraint_casts(result["constraints"])
    return result


def main():
    jar = ROOT / "backend/build/libs/studyroom-backend-0.1.0.jar"
    if not jar.is_file():
        raise RuntimeError("먼저 Gradle test bootJar를 실행해 주세요.")
    env = {key: value for key, value in os.environ.items()
           if not key.startswith(("SPRING_", "SERVER_", "DB_", "POSTGRES_", "PG", "STUDYROOM_", "E2E_", "DEV_"))
           and key not in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "JAVA_OPTS", "SESSION_COOKIE_SECURE")}
    db_password = secrets.token_urlsafe(24)
    password, operator_password = ["Aa1!" + secrets.token_urlsafe(24) for _ in range(2)]
    env.update(POSTGRES_USER="recovery_check", POSTGRES_DB="recovery_check", POSTGRES_PASSWORD=db_password,
               DB_NAME="recovery_check", DB_USER="recovery_check", DB_PASSWORD=db_password,
               DB_HOST="127.0.0.1", SERVER_ADDRESS="127.0.0.1", SESSION_COOKIE_SECURE="false",
               SPRING_CONFIG_LOCATION="classpath:/application.yml")
    db = yaml.safe_load((ROOT / "compose.yaml").read_text())["services"]["db"]
    prefix = "studyroom-recovery-" + uuid.uuid4().hex[:12]
    names = [prefix + "-source", prefix + "-target"]
    attempted, servers = [], []
    logs = ROOT / "backend/build/tmp/db-recovery"
    logs.mkdir(parents=True, exist_ok=True)
    contract = ApiContract(ROOT / "docs/api.yaml")
    private = [db_password, password, operator_password]
    previous_handler = signal.signal(signal.SIGTERM, _interrupted)

    def sql_command(name):
        return ["docker", "exec", "-i", name, "psql", "-X", "-At", "-v", "ON_ERROR_STOP=1", "-U", env["DB_USER"], "-d", env["DB_NAME"]]

    def sql(name, statement):
        return run(sql_command(name), env=env, input=statement)

    def start(name):
        port = run(["docker", "port", name, "5432/tcp"], env=env).rsplit(":", 1)[1]
        app_env = {**env, "DB_PORT": port, "SERVER_PORT": str(free_port())}
        log_path = logs / (uuid.uuid4().hex + ".log")
        with log_path.open("w") as log:
            log_path.chmod(0o600)
            server = subprocess.Popen(["java", "-XX:ActiveProcessorCount=2", "-jar", str(jar)], cwd=ROOT,
                                      env=app_env, stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
            servers.append(server)
        base = "http://127.0.0.1:" + app_env["SERVER_PORT"]
        http = urllib.request.build_opener(_RejectRedirects())
        deadline = time.monotonic() + 50
        while True:
            if server.poll() is not None:
                raise RuntimeError("복원 검사 서버 기동 실패. 비공개 서버 로그를 확인해 주세요.")
            try:
                with http.open(base + "/api/v1/ops/health", timeout=2) as response:
                    if response.status == 200:
                        return server, base, app_env
            except OSError:
                pass
            if time.monotonic() > deadline:
                raise RuntimeError("복원 검사 서버 준비 시간 초과")
            time.sleep(.2)

    def restore(name, path, *, fails=False):
        with path.open("rb") as archive:
            result = subprocess.run(["docker", "exec", "-i", name, "pg_restore", "--no-owner", "--no-privileges",
                                     "--single-transaction", "--exit-on-error", "-U", env["DB_USER"], "-d", env["DB_NAME"]],
                                    env=env, stdin=archive, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=120)
        if (result.returncode != 0) != fails:
            raise RuntimeError("백업 복원 명령의 성공/실패가 예상과 다릅니다.")

    try:
        with tempfile.TemporaryDirectory(prefix=prefix + "-", dir=logs) as folder:
            backup = Path(folder) / "database.dump"
            for name in names:
                attempted.append(name)
                run(["docker", "run", "-d", "--name", name, "--label", "studyroom.test=db-recovery",
                     "-p", "127.0.0.1::5432", "-e", "POSTGRES_USER", "-e", "POSTGRES_DB", "-e", "POSTGRES_PASSWORD",
                     db["image"], *db["command"]], env=env)
                deadline = time.monotonic() + 30
                while subprocess.run(["docker", "exec", name, "pg_isready", "-U", env["DB_USER"]], capture_output=True, timeout=5).returncode:
                    if time.monotonic() > deadline:
                        raise RuntimeError("복원 검사용 DB 준비 시간 초과")
                    time.sleep(.2)
            source, target = names
            source_server, base, app_env = start(source)
            member = Client(base, contract, private)
            emails = ["recovery-" + uuid.uuid4().hex + "@example.test" for _ in range(3)]
            actors = []
            for email in emails[:2]:
                actors.append(member.request("post", "/api/v1/auth/signup", 201, csrf=True,
                              body={"name": "복원가상회원", "email": email, "password": password, "passwordConfirmation": password}))
            member.request("post", "/api/v1/auth/login", 200, csrf=True, body={"email": emails[0], "password": password})
            operator_env = {**app_env, "STUDYROOM_ADMIN_EMAIL": emails[2], "STUDYROOM_ADMIN_NAME": "복원가상운영자", "STUDYROOM_ADMIN_PASSWORD": operator_password}
            run(["java", "-XX:ActiveProcessorCount=2", "-Dloader.main=com.studyroom.auth.AccountAdminCommand", "-cp", str(jar),
                 "org.springframework.boot.loader.launch.PropertiesLauncher", "bootstrap-admin"], env=operator_env)
            room = sql(source, "INSERT INTO rooms(name,location,capacity,status) VALUES ('복원 가상룸','가상시설',4,'ACTIVE') RETURNING id;").splitlines()[0]
            other_room = sql(source, "INSERT INTO rooms(name,location,capacity,status) VALUES ('복원 비활성룸','가상시설',4,'INACTIVE') RETURNING id;").splitlines()[0]
            detail = member.request("get", "/api/v1/rooms/{roomId}", 200, path="/api/v1/rooms/" + room)
            tomorrow = (datetime.fromisoformat(detail["serverNow"].replace("Z", "+00:00")).astimezone(ZoneInfo("Asia/Seoul")).date() + timedelta(days=1))
            booking = {"roomId": room, "startAt": f"{tomorrow}T10:00:00+09:00", "endAt": f"{tomorrow}T11:00:00+09:00", "attendeeCount": 2}
            reservation = member.request("post", "/api/v1/reservations", 201, body=booking, csrf=True)
            extension_template = "/api/v1/reservations/{reservationId}/extension"
            extension_path = "/api/v1/reservations/" + reservation["id"] + "/extension"
            extended = member.request("patch", extension_template, 200, path=extension_path,
                                      body={"endAt": f"{tomorrow}T11:30:00+09:00"}, csrf=True)
            assert extended["originalEndAt"] == reservation["endAt"], "백업 전 최초 종료 보존 실패"
            actor = actors[0]["id"]
            # 미구현 취소/제한 API 대체 성공이 아닌, 오직 격리된 복원 fixture이다.
            sql(source, f"""INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status,cancelled_at,cancelled_by)
                VALUES ({actor},{other_room},'{tomorrow}T12:00:00+09:00','{tomorrow}T13:00:00+09:00',1,'CANCELLED',current_timestamp,{actor});
                INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES ({room},{actor},'{tomorrow}T14:00:00+09:00','{tomorrow}T15:00:00+09:00','가상점검','ACTIVE');
                INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status,released_by,released_at) VALUES ({other_room},{actor},'{tomorrow}T16:00:00+09:00','{tomorrow}T17:00:00+09:00','가상해제','RELEASED',{actor},current_timestamp);
                INSERT INTO audit_logs(actor_id,actor_type,action,resource_type,resource_id,changes) VALUES ({actor},'MEMBER','ROOM_UPDATED','ROOM',{room},'{{"capacity":4}}');""")
            _stop_server(source_server)
            source_snapshot = snapshot(lambda statement: sql(source, statement))
            assert len(source_snapshot["rows"]) == 6, "복원 대상 테이블 범위를 검토해 주세요."
            write_archive(backup, ["docker", "exec", source, "pg_dump", "--format=custom", "-U", env["DB_USER"], "-d", env["DB_NAME"]], env)
            assert backup.stat().st_mode & 0o777 == 0o600, "검사 백업 파일 권한 불일치"
            run(["docker", "stop", source], env=env)
            assert run(["docker", "inspect", "-f", "{{.State.Running}}", source], env=env) == "false", "원본 DB 미중지"
            print("PASS: 가상 데이터 백업·0600 custom archive·원본 서버/DB 중지", flush=True)

            empty = snapshot(lambda statement: sql(target, statement))
            corrupt = Path(folder) / "corrupt.dump"
            corrupt.touch(mode=0o600)
            corrupt.write_bytes(b"PGDMPbroken")
            restore(target, corrupt, fails=True)
            assert snapshot(lambda statement: sql(target, statement)) == empty, "손상 백업 후 대상 변경"
            sql(target, "CREATE TABLE recovery_sentinel(id bigint);INSERT INTO recovery_sentinel VALUES(7);CREATE UNIQUE INDEX rooms_pkey ON recovery_sentinel(id);")
            sentinel = snapshot(lambda statement: sql(target, statement))
            restore(target, backup, fails=True)
            assert snapshot(lambda statement: sql(target, statement)) == sentinel, "실패한 복원의 부분 상태가 남았습니다."
            sql(target, "DROP TABLE recovery_sentinel;")
            assert snapshot(lambda statement: sql(target, statement)) == empty, "빈 복원 대상 준비 실패"
            print("PASS: 손상 archive 거절·후반 제약 충돌 복원 전체 롤백·기존 sentinel 보존", flush=True)

            restore(target, backup)
            restored = snapshot(lambda statement: sql(target, statement))
            different = [key for key in source_snapshot if restored[key] != source_snapshot[key]]
            assert not different, "복원 비교 차이: " + ",".join(different)
            print("PASS: 6개 테이블 전체 행·5개 identity 시퀀스·FK/CHECK/GiST·인덱스·함수·확장·Flyway 대조", flush=True)
            _, target_base, _ = start(target)
            assert snapshot(lambda statement: sql(target, statement)) == source_snapshot, "JAR 기동이 복원 데이터를 변경했습니다."
            member.base = target_base
            member.request("get", "/api/v1/auth/me", 401)
            member.request("post", "/api/v1/auth/login", 200, csrf=True, body={"email": emails[0], "password": password})
            assert member.request("get", "/api/v1/auth/me", 200)["id"] == actor
            member.request("post", "/api/v1/reservations", 409, body=booking, csrf=True)
            operator = Client(target_base, contract, private)
            operator.request("post", "/api/v1/auth/login", 200, csrf=True, body={"email": emails[2], "password": operator_password})
            page = operator.request("get", "/api/v1/admin/reservations", 200)
            assert page["totalElements"] == 2, "복원 예약/취소 내역 누락"
            availability = member.request("get", "/api/v1/rooms/{roomId}/availability", 200, path=f"/api/v1/rooms/{room}/availability?date={tomorrow}")
            assert len(availability["slots"]) == 21, "복원 예약/제한 가용성 불일치"
            restored_detail = member.request("get", "/api/v1/reservations/{reservationId}", 200,
                                              path="/api/v1/reservations/" + reservation["id"])
            assert restored_detail["originalEndAt"] == reservation["endAt"] and restored_detail["endAt"] == extended["endAt"], "복원된 연장 원본/종료 불일치"
            old_audits = sql(target, "SELECT count(*) FROM audit_logs WHERE action='RESERVATION_EXTENDED';")
            repeated = member.request("patch", extension_template, 200, path=extension_path,
                                      body={"endAt": f"{tomorrow}T11:30:00+09:00"}, csrf=True)
            assert repeated["updatedAt"] == extended["updatedAt"] and sql(target, "SELECT count(*) FROM audit_logs WHERE action='RESERVATION_EXTENDED';") == old_audits
            member.request("patch", extension_template, 400, path=extension_path,
                           body={"endAt": f"{tomorrow}T12:30:00+09:00"}, csrf=True, code="INVALID_RESERVATION_EXTENSION")
            print("PASS: 복원된 연장 원본/종료·반복200 시각/감사 불변·누적초과400·가용성21", flush=True)
            # 원본 snapshot에 기록된 최대 ID보다 큰 새 행이 생성되는지 실제 API로 검사한다.
            new_account = member.request("post", "/api/v1/auth/signup", 201, csrf=True, body={"name": "복원후회원", "email": "after-" + uuid.uuid4().hex + "@example.test", "password": password, "passwordConfirmation": password})
            assert int(new_account["id"]) > max(row["id"] for row in source_snapshot["rows"]["members"]), "회원 identity 손실"
            created = member.request("post", "/api/v1/reservations", 201, csrf=True, body={**booking, "startAt": f"{tomorrow}T11:30:00+09:00", "endAt": f"{tomorrow}T12:30:00+09:00"})
            assert int(created["id"]) > max(row["id"] for row in source_snapshot["rows"]["reservations"]), "예약 identity 손실"
            for statement, state in [
                (f"UPDATE members SET role='INVALID' WHERE id={actor}", "23514"),
                (f"UPDATE rooms SET status='INVALID' WHERE id={room}", "23514"),
                (f"UPDATE reservations SET status='INVALID' WHERE id={reservation['id']}", "23514"),
                ("UPDATE closures SET status='INVALID' WHERE status='ACTIVE'", "23514"),
                (f"UPDATE reservations SET member_id=9223372036854775807 WHERE id={reservation['id']}", "23503"),
                (f"UPDATE rooms SET capacity=0 WHERE id={room}", "23514"),
                (f"INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) SELECT {actors[1]['id']},room_id,start_at,end_at,1,'ACTIVE' FROM reservations WHERE id={reservation['id']}", "23P01"),
            ]:
                result = subprocess.run(sql_command(target) + ["-v", "VERBOSITY=sqlstate"], env=env, input="BEGIN;" + statement + ";ROLLBACK;", text=True, capture_output=True, timeout=10)
                assert result.returncode != 0 and re.search(r"\b" + state + r"\b", result.stderr), "복원 DB 제약 실패 원인 불일치"
            assert sql(target, "SELECT count(*) FROM reservations WHERE status='ACTIVE';") == "2", "복원 후 최종 예약 불일치"
            assert sql(target, "SELECT count(*) FROM reservations WHERE status='CANCELLED';") == "1", "취소 기록 손실"
            print("PASS: 복원 JAR/Flyway validate·옛 세션401·재로그인·관리자/가용성·예약409/201·새 identity·SQLSTATE23503/23514/23P01·최종 ACTIVE2/CANCELLED1", flush=True)
    finally:
        failed = False
        try:
            for server in servers:
                try:
                    _stop_server(server)
                except Exception:
                    failed = True
            for name in attempted:
                try:
                    assert re.fullmatch(r"studyroom-recovery-[0-9a-f]{12}-(source|target)", name)
                    remaining = run(["docker", "ps", "-aq", "--filter", "name=^/" + name + "$"], env=env)
                    if remaining:
                        run(["docker", "rm", "-f", "-v", name], env=env)
                except Exception:
                    failed = True
            if failed:
                raise RuntimeError("자기 복원 검사 자원 정리 실패. 전용 Docker 상태를 확인해 주세요.")
            print("PASS: 자기 임시 JVM·DB 두 개/익명 볼륨·백업 파일 정리", flush=True)
        finally:
            signal.signal(signal.SIGTERM, previous_handler)


if __name__ == "__main__":
    main()
