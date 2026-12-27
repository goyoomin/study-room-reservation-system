"""새 임시 DB·서버·Vite만 사용하여 실제 브라우저 인증을 검증한다. 기존 dev DB/서버는 유지한다."""
import os
from pathlib import Path
import secrets
import signal
import socket
import subprocess
import time
import urllib.request
import uuid
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

ROOT = Path(__file__).resolve().parents[2]
IMAGE = 'postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9'


def free_port():
    with socket.socket() as listener:
        listener.bind(('127.0.0.1', 0))
        return listener.getsockname()[1]


def run(args, **kwargs):
    return subprocess.run(args, text=True, capture_output=True, timeout=90, check=True, **kwargs).stdout.strip()


def wait_http(url, process):
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError('검증 서버가 종료되었습니다. build/tmp/auth-e2e 로그를 확인해 주세요.')
        try:
            with urllib.request.urlopen(url, timeout=2) as response:
                if response.status == 200:
                    return
        except (OSError, TimeoutError):
            pass
        time.sleep(.2)
    raise RuntimeError('검증 서버 준비 시간 초과')


def main():
    jar = ROOT / 'backend/build/libs/studyroom-backend-0.1.0.jar'
    if not jar.exists():
        raise RuntimeError('먼저 ./backend/gradlew -p backend bootJar를 실행해 주세요.')
    name = 'studyroom-auth-e2e-' + uuid.uuid4().hex[:12]
    env = {key: value for key, value in os.environ.items()
           if not key.startswith(('SPRING_', 'SERVER_', 'DB_', 'STUDYROOM_', 'POSTGRES_', 'E2E_', 'DEV_'))
           and key not in ('JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS', 'JAVA_OPTS')}
    env['SPRING_CONFIG_LOCATION'] = 'classpath:/application.yml'
    env.update(POSTGRES_USER='studyroom_e2e', POSTGRES_DB='studyroom_e2e', POSTGRES_PASSWORD=secrets.token_urlsafe(32))
    logs = ROOT / 'backend/build/tmp/auth-e2e'
    logs.mkdir(parents=True, exist_ok=True)
    processes = []
    handles = []
    try:
        run(['docker', 'run', '-d', '--name', name, '--label', 'studyroom.test=auth-e2e',
             '-p', '127.0.0.1::5432', '-e', 'POSTGRES_USER', '-e', 'POSTGRES_DB', '-e', 'POSTGRES_PASSWORD', IMAGE, '-c', 'log_error_verbosity=terse', '-c', 'log_min_error_statement=panic', '-c', 'log_parameter_max_length_on_error=0'], env=env)
        deadline = time.monotonic() + 30
        while True:
            ready = subprocess.run(['docker', 'exec', name, 'pg_isready', '-h', '127.0.0.1', '-U', env['POSTGRES_USER']], capture_output=True, timeout=5)
            if ready.returncode == 0:
                break
            if time.monotonic() >= deadline:
                raise RuntimeError('임시 DB 준비 시간 초과')
            time.sleep(.2)
        db_port = run(['docker', 'port', name, '5432/tcp']).rsplit(':', 1)[1]
        server_port, vite_port = free_port(), free_port()
        while server_port == vite_port:
            vite_port = free_port()
        env.update(DB_HOST='127.0.0.1', DB_PORT=db_port, DB_NAME=env['POSTGRES_DB'], DB_USER=env['POSTGRES_USER'],
                   DB_PASSWORD=env['POSTGRES_PASSWORD'], SERVER_PORT=str(server_port), SERVER_ADDRESS='127.0.0.1',
                   SESSION_COOKIE_SECURE='false', E2E_JAR=str(jar),
                   JUPYTERHUB_SERVICE_PREFIX='/jupyter/user/auth-e2e/',
                   DEV_API_PROXY_TARGET=f'http://127.0.0.1:{server_port}')
        prefix = '/jupyter/user/auth-e2e/proxy/absolute/5173/'
        env['E2E_BASE_URL'] = f'http://127.0.0.1:{vite_port}{prefix}'
        env['E2E_DB_CONTAINER'] = name
        def start(args, cwd, label):
            path = logs / (label + '.log')
            handle = path.open('w'); path.chmod(0o600); handles.append(handle)
            proc = subprocess.Popen(args, cwd=cwd, env=env, stdout=handle, stderr=subprocess.STDOUT, start_new_session=True)
            processes.append(proc)
            return proc
        backend = start(['java', '-jar', str(jar)], ROOT, 'backend')
        wait_http(f'http://127.0.0.1:{server_port}/api/v1/ops/health', backend)
        # 모든 테스트는 하나의 운영자 자격으로 별도 관리 JVM을 사용하되 대상 계정은 각자 생성한다.
        env['E2E_OPERATOR_EMAIL'] = 'operator-' + uuid.uuid4().hex + '@example.test'
        env['E2E_OPERATOR_PASSWORD'] = 'E2e-only-pass-2026!'
        operator_env = {**env, 'STUDYROOM_ADMIN_EMAIL': env['E2E_OPERATOR_EMAIL'],
                        'STUDYROOM_ADMIN_NAME': '가상운영자', 'STUDYROOM_ADMIN_PASSWORD': env['E2E_OPERATOR_PASSWORD']}
        output = run(['java', '-Dloader.main=com.studyroom.auth.AccountAdminCommand', '-cp', str(jar),
                      'org.springframework.boot.loader.launch.PropertiesLauncher', 'bootstrap-admin'], env=operator_env)
        if '완료' not in output:
            raise RuntimeError('임시 운영자 생성 실패')
        tomorrow = datetime.now(ZoneInfo('Asia/Seoul')).date() + timedelta(days=1)
        blocked = tomorrow + timedelta(days=1)
        after_blocked = blocked + timedelta(days=1)
        env['E2E_AVAILABLE_DATE'] = str(tomorrow)
        env['E2E_BLOCKED_DATE'] = str(blocked)
        env['E2E_BOOKING_DATE_DESKTOP'] = str(tomorrow + timedelta(days=3))
        env['E2E_BOOKING_DATE_MOBILE'] = str(tomorrow + timedelta(days=4))
        # 이 실행기가 만든 임시 DB에만 가상 점유·긴 텍스트 회귀 데이터를 넣는다.
        seed = f"""
            INSERT INTO members(id,email,password_hash,name,role) OVERRIDING SYSTEM VALUE VALUES (800,'occupancy@example.test','fake-hash','가상 점유자','USER'), (801,'admin-search-owner@example.test','fake-hash',repeat('Z',50),'USER');
            INSERT INTO rooms(id,name,location,capacity,description,status) OVERRIDING SYSTEM VALUE VALUES
              (9007199254740993,'가상 스터디룸 A','2층 조용한 구역',6,'함께 공부할 수 있는 가상 공간입니다.','ACTIVE'),
              (9007199254740994,repeat('W',50),repeat('L',100),4,repeat('D',1000),'ACTIVE'),
              (9007199254740995,'통합 검증 스터디룸','가상 시설 2층',4,'인증과 공개 룸 조회 연결 검증','ACTIVE'),
              (9007199254740996,'예약 검증 전용룸','가상 시설 3층',4,'실제 예약 생성 검증','ACTIVE'),
              (9007199254740997,repeat('R',50),'가상 시설 4층',6,'운영검색 전용','ACTIVE'),
              (9007199254740998,'비활성 운영검색룸','가상 시설 5층',4,'비활성 내역 보존','INACTIVE');
            INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status)
              VALUES (800,9007199254740993,'{tomorrow}T10:00:00+09:00','{tomorrow}T11:00:00+09:00',2,'ACTIVE');
            INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES
              (9007199254740993,800,'{tomorrow}T12:00:00+09:00','{tomorrow}T13:00:00+09:00','가상 점검','ACTIVE'),
              (9007199254740993,800,'{blocked}T00:00:00+09:00','{after_blocked}T00:00:00+09:00','가상 종일 점검','ACTIVE');
        """
        seed += f"""
            INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status,created_at)
              SELECT 801,9007199254740997,'{tomorrow}T09:00:00+09:00'::timestamptz + n*interval '30 minutes',
                '{tomorrow}T09:30:00+09:00'::timestamptz + n*interval '30 minutes',2,'ACTIVE',now()+n*interval '1 second'
                FROM generate_series(0,19) n;
            INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status,cancelled_at,cancelled_by,created_at)
              SELECT 801,9007199254740997,'{tomorrow}T09:00:00+09:00'::timestamptz + n*interval '30 minutes',
                '{tomorrow}T09:30:00+09:00'::timestamptz + n*interval '30 minutes',2,'CANCELLED',now(),801,now()+(20+n)*interval '1 second'
                FROM generate_series(0,1) n;
            INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status,cancelled_at,cancelled_by)
              VALUES (801,9007199254740998,'{tomorrow}T10:00:00+09:00','{tomorrow}T11:00:00+09:00',2,'CANCELLED',now(),801);
        """
        run(['docker', 'exec', '-i', name, 'psql', '-v', 'ON_ERROR_STOP=1', '-U', env['POSTGRES_USER'],
             '-d', env['POSTGRES_DB']], env=env, input=seed)
        frontend = start(['npm', 'exec', '--', 'vite', '--port', str(vite_port), '--strictPort'], ROOT / 'frontend', 'frontend')
        wait_http(env['E2E_BASE_URL'], frontend)
        print('격리된 PostgreSQL·실행 JAR·Jupyter 경로 Vite 준비 완료', flush=True)
        tests = subprocess.Popen(['npm', 'run', 'test:e2e'], cwd=ROOT / 'frontend', env=env, start_new_session=True)
        processes.append(tests)
        if tests.wait(timeout=180) != 0:
            raise RuntimeError('브라우저 검증 실패')
        final = run(['docker', 'exec', name, 'psql', '-At', '-v', 'ON_ERROR_STOP=1', '-U', env['POSTGRES_USER'],
                     '-d', env['POSTGRES_DB'], '-c', "SELECT count(*),count(DISTINCT member_id) FROM reservations WHERE room_id=9007199254740996 AND status='ACTIVE'"], env=env)
        if final != '2|2':
            raise RuntimeError('예약 E2E의 최종 DB 행 수가 기대와 다릅니다.')
        print('실제 예약 최종 DB: ACTIVE 2건·서로 다른 회원 2명, 중복 신청 추가 저장 없음', flush=True)
    finally:
        for process in reversed(processes):
            if process.poll() is not None:
                continue
            os.killpg(process.pid, signal.SIGTERM)
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL); process.wait()
        for handle in handles:
            handle.close()
        subprocess.run(['docker', 'rm', '-f', '-v', name], capture_output=True, timeout=20)


if __name__ == '__main__':
    main()
