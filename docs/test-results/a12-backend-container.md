# A12-1 백엔드 컨테이너 검증 기록

송원진, 2026-12-15~16 UTC. 본인 기능 브랜치 wonjin/feature-a12-backend-container에서 수행했다.
설계/범위는 [실행 안내](../backend-container.md), 공통 파일 영향과 선행 관계는 [협업 문서](../collaboration.md)를 따른다.
구현 검증과 두 팀원의 공동 승인·실제 dev 병합은 별개다.

## 소스와 환경

기준 dev243af0b71fd2f5f7efbb1cb86ff41f48d3b41fc6.
PR23 ebeefb515610ef16136cbe06ca1df1e1c4e1e9a9와 최신 PR19 697a8bd89197bde23e1b48b0a1a65b49bfa37a96을
원본 커밋/작성자를 보존해 개인 브랜치에 merge했다. foundation 최종 618b5847c89a0f6bdf95401a8a3dbf1cad1ac862.
예약/운영자 기능, 양쪽 인증 경계, 실제 데스크톱/모바일 시나리오, 최신 PR19 lock 버전을 보존했다.
백엔드 애플리케이션 소스·의존성·Flyway는 PR23와 같으며 RoomQuery 테스트의 익명 운영자 경로 401 단언 한 개를 보존했다.

| 항목 | 실제 확인 |
| --- | --- |
| 로컬 | Jupyter Linux ARM64, Docker Server 29.6.2, Compose 5.2.0 |
| 빌드 | Java 21.0.13.1+2, Gradle 9.9.3, Spring Boot 4.1.3 |
| 프론트 | Node 24.22.2, npm 11.19.1, Playwright 1.65.2/Chromium 159 |
| 실행 이미지 | Temurin 21.0.13.1_2-jre-noble, digest d8c4be3c3bfbb003cf84ce7ad32dd73533cee8f21bd8a0a1f9a38eaddcdfd443 |
| DB | 기존 PostgreSQL 17.12 고정 digest, 실제 TCP/Flyway/SQL |
| 데이터 | 검사별 UUID 프로젝트·임의 암호·가상 계정/룸/예약 |

Dockerfile 첫 제품 a5a4604, 비루트 JAR 권한 보완 cb011af.
컨테이너/Compose/실제 회귀 검사 제품 7991d8664d9884044f264f9f89e7d5bed30ed30c.
각 제품 이후 문서/CI 연결 변경은 별도 커밋이며 최종 GitHub Actions 결과는 아래 상태와 구분한다.

## 실제 결과

| 명령/범위 | 실행 소스·시점 UTC | 결과 |
| --- | --- | --- |
| Gradle clean test bootJar (CPU/worker 2 제한) | foundation merge 직전 동일 소스, 12-15 18:01~18:02:45 | 264건, 실패·오류·skip 0, BUILD SUCCESSFUL 1m27s, 셸 exit0 |
| npm ci/test/typecheck/lint/build | foundation 동일 트리, 12-15 17:58~17:59:23 | Node 4 + Vitest 73 통과, 타입/린트/빌드 exit0 |
| 로컬 이미지 빌드·실행 probe | cb011af, 12-15 18:04 | UID10001/Java21/curl/호스트와 JAR SHA 일치 |
| python3 backend/scripts/verify_compose.py | 7991d86과 같은 Compose, 12-16 04:12~04:13 | 기존 DB 검사 3개 통과 |
| python3 backend/scripts/verify_backend_container.py | 7991d86, 12-16 04:13~04:15 | 실제 8개 그룹 통과, exit0, 임시 프로젝트/볼륨/이미지 정리 |
| 실제 PG/JAR/Jupyter prefix 브라우저 | 7991d86 앱 소스, 12-16 | 13개 통과 39.9s, 최종 예약 ACTIVE2/서로 다른 회원2/중복 추가 저장 없음 |
| 모의 API 반응형 브라우저 6개·문서/API·PR 규칙 | 최종 문서 트리 | 모의 브라우저 6개 2.4s·OpenAPI20동작/23schema/16계약/80문서링크·PR규칙7개 통과 |
| Docker CLI 빌드 컨텍스트 검사 | a26b98e, 12-16 04:24 | 가상 개인설정/소스/다른 JAR/임시 로그 제외·필수 JAR 포함 통과 |
| GitHub Actions | 최종 PR head | 제출 전 기록. 최종 결과는 PR Checks와 이슈24에 별도 기록 |

서버 명령은 저장소 루트의 ./backend/gradlew -p backend clean test bootJar --max-workers=2 --no-daemon --console plain.
로컬 Docker 접속·Testcontainers host/socket override와 JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=2를 환경에서 공급했다.
프론트 명령은 npm --prefix frontend ci/test/run typecheck/run lint/run build.
실제 브라우저 명령은 python3 backend/scripts/verify_auth_e2e.py이며 별도 PG와 호스트 JAR를 사용한다.
이 브라우저 검사를 컨테이너 이미지 안에서 실행했다고 해석하지 않는다. 컨테이너 경로는 위 8개 HTTP/SQL 그룹이 담당한다.
폰트/공유 라이브러리 경로는 로컬 환경에서만 공급하며 저장소에 개인 경로를 하드코딩하지 않는다.

컨테이너 8개 그룹은 다음을 실제 실행했다.

1. Docker 빌드, 숫자 UID10001, Java 21, curl, 호스트/이미지 JAR SHA 일치.
2. 기본 Compose DB 단독 실행, app 기동, 공개 HTTP health200, Flyway 성공 4건.
3. 읽기 전용 rootfs, /tmp 쓰기 가능·/app 쓰기 거절, capability/권한 상승 제한, 메모리/PID 제한, PID1 Java.
4. 익명 조회/예약401, CSRF 없는 가입403, 가입·로그인·세션, USER 운영 경로403, 일회성 명령 운영자 생성·ADMIN 조회200.
5. 예약 HTTP201·문자열 식별자, 중복409/RESERVATION_CONFLICT, 최종 DB 활성 예약 1건.
6. 실제 DB 중지→HTTP503와 unhealthy, DB 복구→200/healthy.
7. 백엔드 재시작→DB 예약 1건/Flyway 4건 보존, 기존 세션으로 auth/me401.
8. 백엔드만 잘못된 DB 암호로 재생성→비정상 종료/healthy 아님, 로그에 테스트 암호 미노출, 정상 설정 복구 후 예약 보존.

운영 계정/실제 개인정보를 사용하지 않았으며 개발 DB에 seed/migration/권한 변경을 수행하지 않았다.
8개 검사의 finally는 자기 UUID 프로젝트만 down --volumes로 정리하고 자기 테스트 이미지 태그만 제거한다.

## 중간 실패와 수정

- Dockerfile 부재로 실제 docker build 실패를 먼저 확인했다.
- 호스트 umask로 JAR 권한이 0600이라 첫 이미지의 비루트 읽기가 Permission denied로 실패했다.
  Dockerfile에서 root 소유 디렉터리0755/JAR0644를 명시하고 같은 빌드/UID/JAR SHA 검사로 성공을 확인했다.
  호스트 JAR 권한과 작성자를 변경하지 않았다.
- Compose backend 부재로 검사기가 실제 이미지/DB 실행 뒤 no such service: backend로 실패했다.
  app 프로필을 추가한 후 실제 검사로 성공을 확인했다.
- 임시 포트0이 Docker 재시작 시32784→32786으로 바뀌어 첫 재시작 검사가 이전 주소에서 시간 초과했다.
  검사기만 새 포트를 조회하도록 보완하고 기존 쿠키를 유지해 401·DB 보존을 다시 검증했다.
- 최초 서버 테스트 도중 pthread_create EAGAIN이 발생해 해당 검사 JVM만 중단했다.
  다음 실행은 Docker 환경 초기화 실패로 103건 중34건 실패했다. 이 결과를 성공으로 집계하지 않았다.
  Docker 접근이 다시 정상인 것을 확인하고 CPU/worker2 제한으로 전체 clean 검사264건을 실제 재실행해 통과했다.
  Docker 중단 주체나 호스트 제한의 정확한 원인은 확인하지 못했으며 앱 코드의 실패로 단정하지 않는다.
- 로컬 Docker legacy builder 사용 중단 예정 경고가 있었다. 직접 빌드는 가능했고 buildx 설치/호스트 설정 변경은 하지 않았다.

## 최종 검토 보완

독립 코드 검토에서 Critical0/Important1/Minor0을 확인했다. Important는 부모 디렉터리 예외가 build 하위 전체를
다시 포함해 임시 DB 설정까지 Docker 데몬에 보낼 수 있는 문제였다. 수정 전 CLI 전송 tar에서 불필요한 산출물을 확인했다.
가상 canary를 넣은 verify_build_context.py의 실제 CLI 검사에서 금지 파일4개가 포함되는 RED를 확인한 뒤,
부모 예외를 제거하고 정확한 실행 JAR 경로 하나만 예외로 남겼다.
같은 검사에서 필수 JAR 포함·금지 파일 제외 GREEN을 확인했다. a26b98e에서 12-16 04:24~04:25에 실제 이미지 빌드/컨테이너 8개 그룹을 다시 실행해 모두 통과했다.
실제 빌드 컨텍스트는66.38MB에서63.7MB로 줄었고 JAR 바이트와 이미지의 SHA가 일치했다.
이 검사는 .dockerignore의 문자열을 검색하지 않고 실제 Docker CLI 전송 tar를 검사한다.
실제 사용자 파일을 수신기에 보내지 않고 고정 가상 fixture만 사용한다. 새 CI 검사로 연결했다.
BuildKit/AMD64 실행은 최종 GitHub Actions에서 실제 확인할 항목으로 남긴다.
팀원 승인·PR 병합은 별도다.

## 남은 검토

선행 PR 승인/실제 dev 병합 후 통합 회귀, 상대 팀원 검토가 남아 있다.
A06/A08/A10과 전체 A11은 이 검증에 포함되지 않는다.
로컬 ARM64를 실제 검사했으며 AMD64/CI는 실행 결과를 확인한 뒤 기록한다.
프론트 이미지·Nginx·HTTPS·운영 DB 권한 분리·백업 복원·부하·다중 인스턴스는 미실행이다.
운영 배포·레지스트리 게시·PR 병합을 수행하지 않았다.

## 기존 미리보기 보존 확인

2026-12-16 조회에서 기존 네 가상 미리보기 DB가 12-15 18:00:46의 같은 시각에 exited/OOMKilled=false임을 확인했다.
본 검사기의 임시 프로젝트와 다른 자원이며 종료 요청 주체는 확인하지 못했다.
기존 메타데이터의 컨테이너명·backend PID/JAR를 확인한 뒤 본인 미리보기 DB만 start했다.
호스트 임시 DB 포트가 달라져 각 기존 백엔드의 DB_PORT만 갱신해 재기동했다. 계정·룸·예약을 다시 seed하거나 삭제하지 않았다.
네 백엔드의 health200을 확인했다. 원래 브랜치/미커밋/프론트 서버와 기존 데이터는 보존했다.

## 최신 선행 통합 재검증 — 2026-12-18 UTC

앞 절은 12-15~16 당시 기록이다. 아래가 이번 통합과 실행의 최신 결과이며 과거 실패를 소급해 성공으로 바꾸지 않는다.

최신 dev `7da841ac8f8432a4e550fb2c81180a128f77f1ec`에서 PR10/12/17의 실제 병합을 확인했다.
PR23 `c7ac5c809e0aebb2c547f8de8f2786f853eb0fac`에는 PR21 `afcad9b`와 PR19 `00acc19`가 포함된다.
두 선행은 merge `9a06b11`·`dc6aa5b`로 원본 이력을 보존해 통합했다.
dev 충돌18파일과 PR23의 협업 문서 충돌1파일은 기존 기능/단언과 양쪽 기록을 유지했다.
통합 제품 SHA는 `dc6aa5bcfb24ed3a3d9c50b7fb0322149e49dc97`이다.
기존 PR25 `51ee0fe` 대비 변경11파일은 문서뿐이며 실행 코드·테스트·의존성/lock·Flyway·Docker/Compose·CI는 바이트 동일하다.
최종 문서 커밋의 원격 CI 결과는 PR25 Checks와 이슈24에서 별도로 확인한다.

환경은 Linux ARM64/Java21.0.13.1/Gradle9.9.3/Node24.22.2/npm11.19.1/Docker29.6.2/Compose5.2.0이다.
PostgreSQL17.12·Temurin JRE digest와 Playwright1.65.2, 기존 테스트 시나리오는 바꾸지 않았다.

| 요구 범위 | 실제 명령·확인 | 결과 |
| --- | --- | --- |
| 서버 전체 | 위 Gradle clean test bootJar, 13:40~13:42 UTC | 264건, 실패·오류·skip0, exit0/83.02초 |
| 프론트 | 새 npm ci 후 npm test/typecheck/lint/build | Node4+Vitest73, 모두 exit0 |
| 실제 브라우저 | python3 backend/scripts/verify_auth_e2e.py | 호스트 JAR·실제PG·Jupyter 경로13개/40.0초, 명령 exit0/50.16초, 최종DB ACTIVE2·서로 다른 회원2 |
| 모의 화면 | npm run test:browser -- --workers=1 | 6개/2.4초, exit0 |
| 기존 DB | python3 backend/scripts/verify_compose.py | 3개, exit0/13.42초 |
| 컨텍스트 | python3 backend/scripts/verify_build_context.py | 실제 CLI의 필수 JAR 포함·개인 설정/소스/임시 로그/다른 JAR 제외, exit0 |
| 실제 컨테이너 | python3 backend/scripts/verify_backend_container.py | 8개 그룹/68.68초, 세션·예약·DB 장애/복구·재시작·잘못된 암호와 자기 자원 정리, exit0 |
| 계약/PR 규칙 | python3 scripts/validate_docs.py / python3 -m unittest discover -s scripts/tests -v | API20동작·23schema·16계약과 PR 규칙7개 통과, 문서 변경 후 재검사 |
| 추가 Docker 브라우저 | 별도 로컬 verify_container_playwright.py, 13:44:36~13:46:00 UTC | 13개/40.0초·최종DB2/회원2 통과, 종료 정리 실패로 전체 명령 exit1 |
| 추가 검사 후 정리 | 연결 복구 후 UUID 전용 cleanup_own_test.py | 해당 프로젝트/볼륨/이미지 정리와 잔여0 확인, 별도 exit0 |
| 기존 화면 보존 | 원래 미리보기 DB/서버 대조 후 복구 | 회원·룸·예약·제한 전체 행 불변, UI/health200 |

로컬 서버는 CPU2/worker2와 Spring test context cache maxSize1을 환경에 명시했다.
일반설정 전체 CI와 구분하며 제품 설정이나 CI 설정에 이 제한을 추가하지 않았다.
13:40~13:44의 기본 회귀 명령은 모두 exit0이었다. 별도 Docker 브라우저 실행의 exit1을 여기에 합쳐 전체 성공으로 세지 않는다.

### 별도 Docker 브라우저와 환경 중단의 구분

기존 E2E13개/fixture를 그대로 사용하고 HTTP 백엔드만 Compose 컨테이너로 바꾼 로컬 어댑터를 실행했다.
이미지 안 JAR와 호스트 빌드의 SHA 일치, HTTP health200을 확인한 뒤 실제 가입/로그인·가용성·예약·운영자 검색·권한 변경을 검증했다.
권한 변경 관리 JVM은 기존 테스트와 같이 호스트의 같은 JAR를 사용한다. 최종 활성 예약2건·서로 다른 회원2명을 SQL로 확인했다.
이 추가 검사는 로컬 보충 검사이며 정규 CI에 편입했다고 표시하지 않는다.
일반 integration-test는 호스트 JAR13개+모의6개, backend-test는 실제 컨테이너8개를 담당한다.

13개 통과/최종DB 확인 이후 finally의 Compose down이 exit1이었고 전용 Docker 소켓이 사라진 상태를 확인했다.
같은 시점 기존 admin API는503, 프론트 HTML은200이었다. cgroup OOM/프로세스 제한 초과 이벤트는0이었다.
13:46:32 조회에는 소켓이 다시 존재했다. 호스트 서비스 변경/재시작은 요청하지 않았으며 중단·복구 주체와 근본 원인은 확정하지 못했다.
연결 재확인 후 이번 UUID 자원만 별도 정리하고 잔여 컨테이너·볼륨0을 검사했다. 임의 비밀번호 설정 파일도 제거했다.
원래 명령의 exit1과 별도 정리의 exit0을 각각 보존한다. 12-16 첫 Docker 브라우저 실패의 원인이 해결됐다고 단정하지 않는다.

기존 admin DB는 exited255/OOMKilled=false였고 동일 컨테이너·볼륨만 start했다.
변경된 호스트 DB 포트에 맞춰 원래 실행 소스/JAR의 본인 백엔드만 재시작했고 프론트 프로세스와 URL은 유지했다.
재기동 전후 회원3명을 포함한 회원·룸·예약·제한 전체 행을 대조해 동일함을 확인했다.
계정 재생성·재seed·비밀번호/역할 변경은 없지만 메모리 세션은 재로그인이 필요할 수 있다.
기본 checkout의 기존 미추적 파일8개와 다른 worktree/미리보기 소스를 유지했다.

PR19/21/23의 실제 승인·dev 병합과 고유민의 검토가 남아 PR25는 초안이다.
A06/A08/A10·프론트 이미지/Nginx/HTTPS·운영DB 최소권한·전체A11·운영배포는 이 재검증의 완료 범위가 아니다.

## Docker 정리 실패 재확인과 보완 — 2026-12-18 UTC

사용자의 실패 재확인·해결 지시에 따라 위 exit1을 다시 조사했다. 이전 실패 기록은 유지한다.
기준선 `ca5258fb8e04c1a83e4a8f2adfb952db44c6f3a9`에서 Docker 직접 브라우저를 변경 없이 실행한 결과,
13개/39.9초·최종DB2건/회원2·자원 정리까지 exit0/64.31초였다(13:58:29 UTC 종료).
0.5초 간격의 소켓/API 관찰129회는 오류0/동일 소켓 inode였고 기존 admin DB는 계속 실행 상태였다.
현재 재현되지 않은 외부 데몬 중단·복구 주체와 호스트 원인은 확정하지 않는다.

### 실제 보완

- 정리 제품 `18a9fdf38750cff46a33c3d297cfe5f8f4ccba18`: backend/scripts/compose_cleanup.py를 기존 컨테이너 검사 finally에 연결했다.
  일시 Docker 통신 오류만 전체60초 안에서 재정리한다. UUID 프로젝트/동일 UUID 이미지 태그를 제한하고 최종 컨테이너·볼륨·이미지 잔여를 검사한다.
  권한/설정 오류·사용 중 이미지·명령 시간 초과·연결 미복구·잔여 자원은 실패다. 실제 기능 테스트 자체는 재시도하지 않는다.
- 테스트 보완 `1130c9eb44ce09603a977fe5e08a2e86e24ae255`: 운영자 E2E가 날짜·룸·상태·정렬·페이지·크기가 일치하는 응답만 기다리도록 했다.
  기존에는 API 경로만 확인해 이전 전체조회24건을 검색 결과22건으로 잘못 채택할 수 있었다. 실제 오류 당시 화면에는 올바른22건이 표시돼 있었다.
- backend-test에는 Python 정리 회귀 단계만 추가했다. 필수 job 이름·서비스 Java/UI/API·의존성/lock·Flyway·Dockerfile/Compose 정의는 바꾸지 않았다.

### 검증과 실패 보존

| 범위 | 실제 검증 | 결과 |
| --- | --- | --- |
| 초기 회귀 RED | 정리 기능 부재를 나타내는 핵심11개 | 11개 실패를 먼저 확인·보존 |
| 정리 함수 회귀 | python3 -m unittest discover -s backend/scripts/tests -v | 최종15개 성공, exit0 |
| 실제 컨테이너 | python3 backend/scripts/verify_backend_container.py, 18a9fdf | 8개 그룹/68.63초·정리 및 잔여 확인까지 exit0 |
| 첫 보완 Docker 화면 | 18a9fdf, 14:06:07 UTC 종료 | 12성공/운영자 데스크톱1실패/전체exit1, 정리 통신 실패2회 주입 후 정리는 성공 |
| E2E 대기 수정 후 Docker 화면 | 1130c9e의 E2E 파일과 동일한 작업 내용, 14:09:20 UTC 종료 | 13개/41.0초·최종DB2건/회원2·정리까지 exit0/67.80초 |
| 프론트 회귀 | npm test / npm run typecheck / npm run lint / npm run build | Node4+Vitest73·타입·Lint·빌드 exit0 |
| 빌드 컨텍스트 | python3 backend/scripts/verify_build_context.py | 실제 CLI의 필수 JAR 포함·금지 파일 제외 성공 |
| 문서/PR 규칙 | python3 scripts/validate_docs.py / python3 -m unittest discover -s scripts/tests -v | 최종 문서 변경 후 실행 결과와 최종SHA CI를 별도 기록 |

정리 회귀는 공용 데몬을 중단하지 않고 외부 Docker CLI 경계만 대체해 일시·영구 장애를 재현했다.
자원 상태와 제한 시간, 다른 자원 보존, 비밀값 미노출, 원래 테스트 실패 유지 여부를 검증했다.
초기 구현 실행에서 부분 중단 픽스처의 복구 시점이3초 제한과 같아 거절된 결과도 보존했다.
제한을 늘리거나 경계 동작을 바꾸지 않고 해당 픽스처를 제한 안에 복구되는 상황으로 교정한 뒤15개를 확인했다.

추가 실제 Docker 화면 검증에서는 정리 요청의 처음 두 번에만 통신 실패 응답을 주입했다.
호스트 데몬이나 미리보기는 중단하지 않았다. 이후 같은 정리 함수가 실제 Docker에서 프로젝트·볼륨·이미지를 제거하고 잔여0을 확인했다.
화면13개와 최종DB 검사는 실제 PostgreSQL·Docker 백엔드·Jupyter 경로 Vite·Chromium에서 실행했다.
추가 화면 실행기는 로컬 어댑터이며 정규CI는 기존처럼 호스트JAR13개+모의6개, backend-test의 실제 컨테이너8개와 새 정리 회귀를 실행한다.
첫 보완 화면의12성공/1실패는 삭제하지 않았고, 그 실행에서도 정리가 성공했다고 전체 테스트 성공으로 바꾸지 않았다.
수정 후 실행에 사용한 E2E 파일 해시와1130c9e의 파일이 일치함을 대조했다.

테스트 종료 후 임의 비밀번호 설정 파일을 제거했다. 기본 checkout·기존 미추적 파일·원래 미리보기 계정과 데이터·다른 worktree를 보존한다.
이번 보완은 검사 정리와 테스트 대기 경합의 해결이며 외부 Docker 데몬 중단 자체의 근본 원인을 해결했다고 주장하지 않는다.
최종 커밋의 원격 CI·실제 실행 단계는 PR25 Checks와 이슈24에서 확인하며 상대 승인·PR병합·운영배포는 별도다.


## 2026-12-26 최신 dev·A11 계약 통합

기준 PR25 `ee92b74101e35d1fc95155cbebfbbafe1f492dbe`, incoming PR27 `b76a43990e1911404a4ffc72a91918db5bdc4d09`(dev `bdbc49e` 포함). 기존 비실행 개인 작업폴더에서 원본 merge했다. 충돌은 협업 문서3개 블록과 운영자 E2E2개 블록이다. 문서는 양쪽 부모의 비공백 행을 보존했고 E2E는 기존1130c9e의 검색/page1조건 일치와 최신 상세·키보드·SPA 권한 회수/개인정보 검사를 모두 유지한다.

서버 제품/Java 테스트·API/ERD·의존성/lock·실제 브라우저 실행기 및 운영자 E2E 한 파일을 제외한 프론트는 incoming과 동일하다(보호198개). API 검사7파일은 원본과 같고, 정리 helper/15회귀·컨테이너 호출·Dockerfile/Compose/.dockerignore/.env.example은 기존 PR25와 같다. 공통 CI는 고정 Python 도구 설치 후 전체41개를 한 번 실행하도록 중복 단계만 합쳤으며 기존 전체 서버/Compose/context/container/API 및 필수 job/최소 권한을 유지한다.

로컬에서 기준15개와 통합41개 Python 검사, fresh npm ci·타입/린트·문서/API·source-policy7·정적/diff 검사를 실행한다. 실제 명령·시간·exit 결과는 단계별 영수증에 보관하고 최종 결과를 이슈24에 기록한다. Playwright 목록 첫 시도는 필수 E2E_BASE_URL 없이 config가 거절해 실행 전 종료했다. 목록 전용 `http://127.0.0.1:1/` 값을 제공하여27개/10파일을 파싱·나열했으며 서버/브라우저/DB를 시작하거나 접속하지 않았다. 이를 실제27개 통과로 세지 않는다.

이번 로컬 PG/전체 backend/실제 서버 브라우저/이미지 검사는 최근 native-thread·Docker 장애 이력으로 NOT RUN이다. 최종 같은 HEAD CI5에서 실제 전체 서버/JAR·Compose/context/container8·Python41/API20/HTTP151/정상coverage20·최종DB/자기UUID정리·actual27/mock22/Node4/Vitest145의 주요 단계와 원시 로그를 확인하고 PR25 Checks/이슈24에 기록한다. 과거15개·컨테이너/브라우저 성공이나2026-12-18의 두 번 통신 실패 주입을 이번 실행으로 소급하지 않는다. 이번 CI 정상 정리와 단위 검사의 통신 오류 대체를 구분한다.

기존 preview 소스/JAR·계정·프로세스/컨테이너·다른 PR·사용자 파일을 보존하고 PR25 Draft/사람 검토 대기를 유지한다. PR34의 같은 ADMIN 재확인 시 운영 제한 초안/필터 소실 P2는 미해결 차단 조건이며 수정·전파·회귀/상대 승인과 실제 dev 병합·전체A11/A12 운영 수용/Nginx·HTTPS·별도PR29 복원 취합은 남아 있다. 자기 승인·Ready·실제 병합·배포·호스트 서비스 변경은 하지 않는다.


## 2026-12-27 DB 중단 응답 누락 경로·진단 보강

기준393b8ef의 이전 backend51992350976은351중1개 AdminReservationApiTest line137에서 실패했고 최신51992353287은 성공했다. 이전 실패의 실제 HTTPstatus/code·SQLState는 short 예외 로그/아티팩트 부재로 확인할 수 없으며 이 한계는 유지한다.

세션 필터의 repository 호출에서 DataAccessException과 별개인 CannotCreateTransactionException이503 응답 경계 밖으로 나가는 경로를 확인했다. 새 필터6개 중2개 FAIL/0ERROR를 실제 재현한 뒤 이 예외만503 처리에 추가했다. 세션을 무효화하거나 업무 API를 계속 실행하지 않고 회복 후 같은 세션은 정상 동작한다. 권한 변경401·익명 흐름·비DB 프로그램 예외 전파는 유지한다. 최초 testfixture의 getContentAsString 예외 선언 누락 컴파일 실패는 별도로 보존했으며 이를 동작 RED로 계산하지 않았다.

진단 기록7개는 최소 인터페이스에서7FAIL→구현 후PASS, Python CLI6개는 정상 보고/실패값 보존2FAIL→전체47개PASS로 검증했다. 로컬 CPU2/worker1/SerialGC의 필터6+진단7+기존제한4=순수Java17개 PASS/실패·오류·skip0, Python47개 PASS다. 진단 파일은 phase/stopped·evicted, 숫자status, 허용된공개code만 저장하고 CI는 제한 크기/정확한 키·타입·코드/두phase 완전성을 검증한 뒤 출력한다. 실제500/401을503으로 바꾸어 보고하지 않는다. 원래 Gradle 테스트가 실패하면 always() 진단 뒤에도 job은 실패로 남는다.

실제 PG 검사는 중단 직후와 풀 연결 폐기 후 각각503/안전한Problem을 요구하며 기존 본문 미노출·보안 단언을 유지한다. 이번 로컬PG/전체 backend/실제 서버 브라우저/이미지 검사는 기존 native-thread/Docker 장애 이력으로 NOT RUN이다. 최종 같은HEAD CI에서 전체 backend/JAR·두phase 실제503 진단·Python47·API20/HTTP151·container8·actual27/mock22/Node4/Vitest145의 실행과 최신check ID를 확인하고 결과를 PR25 Checks와 이슈24에 기록한다. 기존 성공을 이번 성공으로 소급하지 않는다.

원래 이전 실패의 정확한 응답값/발생 원인을 사후 복원한 것은 아니다. 이번에 독립 재현한 예외 누락과 실제 PG 중단 두 상태의 검증을 구분한다. 기존 PR34 P2/정책확장값 문서Minor·사람 승인/실제 dev 병합·운영수용은 별도이며 preview/JAR·계정·타 PR·사용자 파일을 보존한다.
