# A12-1 백엔드 컨테이너 실행

검사한 실행 JAR을 Java 21 JRE 이미지에 담고 PostgreSQL과 함께 실행한다.
현재는 개발용 단일 백엔드 실행 기반이다. 프론트 이미지·Nginx·HTTPS·운영 DB 권한 분리·배포는 후속 공동 작업이다.
담당은 송원진이며 프론트/Actions 취합 담당 고유민과의 공동 파일 영향은 [협업 기록](collaboration.md)에 남긴다.

2026-12-26 최신 개인 통합 기준은 PR27 `b76a439`(dev `bdbc49e` 포함)이다. 룸 관리·내 예약/취소·운영 제한과
API20개 계약 검증을 포함하며, 기존 Docker 정리15개와 API 계약26개를 합친 Python41개를 CI에서 한 번 실행한다.
아래2026-12-18 설명과 검증 기록은 당시 이력이다. 실제 dev 병합·사람 승인 및 전체 운영 수용과 구분한다.

2026-12-18 통합 기준은 dev `7da841a`와 PR23 `c7ac5c8`이다. PR10/12/17은 실제 병합됐고,
PR19/21/23의 승인·dev 병합은 남아 PR25를 초안으로 유지한다. 선행 동기화 `ca5258f`에서는 문서만 변경했다.
후속 보완은 검사 자원 정리의 일시 연결 장애 처리와 운영자 E2E의 응답 대기 조건이며, 서비스 앱·의존성/lock·Flyway·Docker/Compose는 유지한다.
최신 실행 결과와 중간 실패·정리 복구는 [검증 기록](test-results/a12-backend-container.md)의 마지막 절을 따른다.

## 빌드와 기동

Java 21, Docker Server와 Compose가 필요하다. 저장소 루트에서 실행한다.
기존 .env는 덮어쓰지 않고 처음 사용할 때만 .env.example을 복사해 개인 임의 DB 암호를 설정한다.
본인 개발 프로젝트와 다른 프로젝트의 DB 볼륨을 섞지 않는다.

~~~sh
./backend/gradlew -p backend clean test bootJar --no-daemon --console plain
docker build -t studyroom-backend:local backend
docker compose --profile app up -d --wait backend
docker compose --profile app ps
curl --fail http://127.0.0.1:8090/api/v1/ops/health
~~~

backend/build/libs/studyroom-backend-0.1.0.jar가 없으면 이미지 빌드가 실패한다.
버전을 바꿀 때는 Gradle의 버전과 Dockerfile의 JAR 경로도 함께 검토한다.
이미지 빌드 자체는 테스트를 실행하지 않으므로 첫 명령을 생략하지 않는다.
BACKEND_IMAGE를 변경했다면 같은 태그로 docker build를 실행한다.
이미지 수정 후에는 docker compose --profile app up -d --wait --force-recreate backend로 기동한다.

기본 docker compose up -d --wait는 기존처럼 DB만 실행한다.
app 프로필은 db의 실제 암호 인증 검사가 통과한 뒤 backend를 시작한다.
백엔드 컨테이너는 내부 db:5432로 연결한다. .env의 DB_PORT는 호스트 DB 포트이며 내부 연결에 사용하지 않는다.
호스트 공개 주소는 127.0.0.1이고 .env의 SERVER_PORT는 호스트 백엔드 포트다.
8090을 다른 실행이 쓰면 .env의 SERVER_PORT=8095처럼 지정하고 curl/Vite 프록시 주소도 맞춘다.
컨테이너 내부 웹 포트는 8090, 내부 수신 주소는 0.0.0.0이다.

Jupyter의 화면 개발 서버는 기존 실행 방법을 따른다.
동일 환경의 Vite에 DEV_API_PROXY_TARGET=http://127.0.0.1:8095를 지정하면 위 예시 포트로 API를 전달한다.
브라우저는 Jupyter 프록시를 통해 Vite 화면으로 접속한다. 백엔드 컨테이너에 React 화면은 포함하지 않는다.

## 실행 이미지와 권한

기반은 eclipse-temurin:21.0.13.1_2-jre-noble이며 다중 플랫폼 manifest digest
sha256:d8c4be3c3bfbb003cf84ce7ad32dd73533cee8f21bd8a0a1f9a38eaddcdfd443로 고정했다.
공식 레지스트리에서 Linux ARM64·AMD64 manifest를 확인했고 ARM64에서 실제 실행했다.
AMD64 실행 결과는 해당 GitHub Actions 실행을 별도로 확인한다.
근거는 [공식 Temurin 이미지](https://hub.docker.com/_/eclipse-temurin)와
[공식 이미지 설명](https://github.com/docker-library/docs/blob/master/eclipse-temurin/README.md)이다.
태그와 digest 갱신은 새 PR에서 JRE·JAR·회귀 검사를 다시 실행해 반영한다.

Dockerfile은 사전 빌드한 JAR만 복사하고 .dockerignore는 해당 경로만 허용한다.
개인 .env, AI 로컬 설정, 소스, 테스트, Gradle 캐시를 빌드 컨텍스트에서 제외한다.
호스트의 엄격한 umask 때문에 JAR가 0600이어도 이미지 안에서는 root 소유 0644로 정규화한다.
사용자는 숫자 UID/GID 10001이며 JAR 소유권을 앱 사용자에게 넘기지 않는다.
PID 1에서 java -jar를 직접 실행한다.

Compose는 읽기 전용 루트, /tmp 전용 tmpfs(64 MiB, noexec/nosuid), capability 전체 제거,
no-new-privileges, 메모리 1 GiB와 프로세스 256개 제한을 적용한다.
운영 부하 용량을 측정한 값은 아니며 실제 사용량에 따라 별도 검증 후 조정한다.
민감정보는 이미지/명령 인수에 넣지 않고 무시된 .env와 환경으로 공급한다.
Docker 접근 사용자는 컨테이너 환경을 조회할 수 있으므로 Docker 접근 권한도 제한한다.

로컬 Jupyter에는 buildx가 없어 실제 검증 가능한 docker build와 이미지 전용 Compose를 사용했다.
Dockerfile은 BuildKit에서도 사용하는 기본 명령만 사용한다. 로컬 legacy builder 경고는 기록했으며
필수 플러그인을 임의 설치하지 않았다. Compose에서 이미지를 자동 빌드하지 않는다.
프로필 동작 근거는 [Compose profiles](https://docs.docker.com/compose/how-tos/profiles/)를 따른다.

## 일회성 운영자 명령

운영자는 자동 생성하지 않는다. [인증 관리 명령](a03-auth.md)의 동일 계약을 컨테이너에서 실행한다.
다음은 Bash의 보안 입력 예시다. 실제 입력을 커밋하거나 로그에 남기지 않는다.

~~~sh
read -r -p '이메일: ' STUDYROOM_ADMIN_EMAIL
read -r -p '이름: ' STUDYROOM_ADMIN_NAME
read -r -s -p '비밀번호: ' STUDYROOM_ADMIN_PASSWORD
export STUDYROOM_ADMIN_EMAIL STUDYROOM_ADMIN_NAME STUDYROOM_ADMIN_PASSWORD
docker compose --profile app exec \
  -e STUDYROOM_ADMIN_EMAIL -e STUDYROOM_ADMIN_NAME -e STUDYROOM_ADMIN_PASSWORD \
  backend java -Dloader.main=com.studyroom.auth.AccountAdminCommand \
  -cp /app/application.jar org.springframework.boot.loader.launch.PropertiesLauncher bootstrap-admin
unset STUDYROOM_ADMIN_EMAIL STUDYROOM_ADMIN_NAME STUDYROOM_ADMIN_PASSWORD
~~~

이미 운영자가 있으면 bootstrap을 거절한다. 관리 명령은 DB를 공유하는 별도 일회성 JVM이다.
상시 웹 컨테이너 환경에 운영자 암호를 추가하지 않는다.
권한 변경은 기존 set-role 명령과 세션 버전 검증 계약을 따른다.

## 상태·중지·데이터 보존

이미지 healthcheck는 내부 /api/v1/ops/health를 호출한다.
정상 200/UP, DB 연결 장애 503/DOWN이며 DB 주소·암호 등의 상세는 공개하지 않는다.
기동 때 DB 암호가 틀리면 Flyway/JPA 초기화 실패로 프로세스가 종료된다.
검사가 한 번 성공했더라도 이후 장애가 발생할 수 있으므로 현재 상태를 확인한다.
depends_on은 최초 기동 조건이며 DB 장애의 자동 복구/백엔드 자동 재시작을 보장하지 않는다.

~~~sh
docker compose --profile app stop backend db
docker compose --profile app up -d --wait backend
docker compose --profile app down
~~~

위 명령은 이름 있는 DB 볼륨을 보존한다. down --volumes/down -v는 DB를 지우므로 평상시 중지에 사용하지 않는다.
서버 세션은 메모리에 저장하므로 백엔드 재시작 후 다시 로그인한다. DB의 회원·예약·Flyway 이력은 보존된다.
이 구성은 세션을 공유하는 다중 인스턴스 운영 구성이 아니다.

## 자동 회귀와 남은 배포 작업

~~~sh
python3 -m pip install -r scripts/requirements-docs.txt
python3 backend/scripts/verify_compose.py
python3 backend/scripts/verify_build_context.py
python3 backend/scripts/verify_backend_container.py
python3 -m unittest discover -s backend/scripts/tests -v
python3 backend/scripts/verify_api_contract.py
python3 backend/scripts/report_db_outage.py
~~~

컨텍스트 검사는 고정 가상 파일만 있는 임시 디렉터리에서 실제 Docker CLI가 보내는 tar를 루프백 수신기로 검사한다.
필수 JAR 포함과 개인 env/로컬 지침/소스/다른 JAR/임시 로그 제외를 검증하며 실제 사용자 파일이나 Docker 데몬을 사용하지 않는다.
컨테이너 검사는 JAR가 필요하며 임시 이미지를 직접 빌드한다. 무작위 Compose 프로젝트, 임의 암호,
가상 계정, 임시 호스트 포트를 사용해 실제 API/DB/권한/재시작/장애를 검사한다.
재시작 시 임시 호스트 포트가 바뀌면 새 주소를 조회하고 기존 세션 쿠키로 401을 검사한다.
검사 종료 시 해당 프로젝트의 볼륨과 이미지까지 정리하고 기존 개발 DB·미리보기에는 접근하지 않는다.
비공개 검사 로그는 무시된 backend/build/tmp/container-check/에 0600으로 저장한다.

[공통 정리 함수](../backend/scripts/compose_cleanup.py)는 이 검사의 UUID 프로젝트와 같은 UUID 이미지 태그만 허용한다.
정리 중 Docker 통신이 일시적으로 끊기면 전체 정리 제한 시간 60초 안에서만 다시 시도한다.
화면/API 테스트 자체를 재시도하지 않으며 원래 실패를 성공으로 바꾸지 않는다.
권한/Compose 설정 오류, 다른 컨테이너가 사용하는 이미지, 응답 시간 초과와 제한 시간 내 연결 미복구는 실패다.
정상 명령 종료 후에도 해당 UUID의 컨테이너·볼륨·이미지가 남으면 실패한다. 강제 이미지 삭제·전역 prune·다른 Docker 소켓 전환은 하지 않는다.
외부 데몬 중단의 원인을 해결하거나 무한 재시작하는 기능은 아니다.

backend-test CI가 JAR 검사, 기존 Compose DB 검사, 정리 함수 회귀, 실제 CLI 컨텍스트 검사, 이 8개 실제 컨테이너 검사를 실행한다.
고정 Python 검사 도구 설치 뒤 API 계약26개·정리15개 전체를 한 번 실행하고 실제 HTTP의20개 operation/정상 응답 계약도 검사한다.
CI에는 운영 Secrets나 레지스트리 업로드를 추가하지 않는다.
현재 HTTP 개발 환경의 SESSION_COOKIE_SECURE=false는 HTTPS 운영 배포 전에 반드시 변경한다.
운영 전에는 프론트 이미지/Nginx 동일 출처, HTTPS/Secure 쿠키, 신뢰 프록시, DB 계정 최소 권한,
백업·복원과 전체 A11 수용 검증을 공동으로 완료한다. 이번 작업에서 운영 배포는 수행하지 않는다.
실제 결과와 중간 실패는 [검증 기록](test-results/a12-backend-container.md)을 따른다.


### DB 중단 HTTP 진단

2026-12-27부터 backend-test는 Gradle 전체 검사 뒤 always() 단계에서 report_db_outage.py를 실행한다. 실제 A09 DB 중단 검사가 만든 build/test-results/outage-http.jsonl의 중단 직후/풀 연결 폐기 후 두phase를 확인하고 정수HTTPstatus와 허용된공개오류code만 출력한다. 본문·계정·세션·SQL은 출력/업로드하지 않는다. 없는 파일/불완전/잘못된 형식은 NOT RUN 또는 실패이며, 올바른 진단 기록의 보고 성공은 원래 HTTP 테스트 성공과 별개다. 원래 Gradle 실패는 계속 backend job 실패로 남는다. 기존41개와 보고CLI6개를 합한 Python47개는 한 번 실행한다.
