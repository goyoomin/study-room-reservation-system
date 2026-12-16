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
