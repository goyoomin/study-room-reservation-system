# A03 인증 검증 기록

작성자 송원진. 기준 dev5109f7d, 개인 브랜치 wonjin/feature-a03-auth.
검증한 제품 소스는 기능 커밋 `5906d711ecb29cf3f1e25c4c9c02d365fac6f90b`로 고정했다. 아래 검사는 커밋 전 동일 제품 소스의 작업 트리에서 실행했고,
E2E 파일 끝 빈 줄 정리와 문서만 이후 정리했다. 이 기록 자체는 별도 문서 커밋으로 추가한다.
고유민 승인 및 원격 CI 확인 전이며 공동 완료로 표시하지 않는다.

## 환경과 범위

2026-12-07 UTC, Netsec 개인 Jupyter Linux ARM64, Java21.0.13.1+2/Gradle9.9.3/Boot4.1.3,
Node24.22.2/npm11.19.1, 전용 Rootless Docker29.6.2/Compose5.2.0, 실제 PostgreSQL17.12 고정 digest.
Playwright1.65.2와 대응 Chromium Headless Shell159.0.8154.6, 데스크톱·Pixel7 에뮬레이션.
기존 dev DB·원래 실행 중인 서버는 유지하고 새 Testcontainers/Compose/임시 DB·포트만 사용했다.

## 실패를 재현한 회귀 검증

- 최초 auth 흐름: 공개 CSRF API가401이라 실패 → 인증 API·세션 저장·ID/토큰 회전 구현 후 통과.
- 6번째 로그인:200으로 통과해 제한 실패 → 계정+IP 실패 창 구현 후429·Retry-After 통과.
- unknown field:400의 기본 Problem에 code 누락 → 인증 전용 우선순위 예외 처리 후 공통 형식 통과.
- API/UI 모듈 부재 → 실제 폼/캐시/CSRF 호출 테스트 구현 후 통과.
- ORM 기본 UNIQUE 로그에 가상 이메일 값 노출 → pgJDBC 상세 제거 후 출력 캡처로 미노출 검증.
- Compose 기본 오류 로그 설정이 상세 행/SQL을 허용 → terse/panic/파라미터0 적용 후 새 DB에서 재검증.
- 폼의 JS lowercase가 Unicode İ를 i+결합점으로 바꿔 DB 정규화와 달라짐 → UI는 경계 공백만 제거하고 DB를 최종 기준으로 유지.

## 실행 중 발견한 환경 문제

최초 브라우저 실행은 페이지 테스트 전에 폰트 부재로 Skia FontConfig FATAL이 발생했다.
시스템 설치/재시작 없이 Debian12 공식 ARM64/공통 패키지의 SHA256을 인덱스와 대조하고
사용자 캐시 `.cache/studyroom-a03-browser-libs`에 라이브러리·DejaVu/Noto CJK 폰트를 추출했다.
개인 FONTCONFIG_FILE과 LD_LIBRARY_PATH로 재실행하여 실제 브라우저3개 시나리오가 통과했다.
최초 환경 실패를 제품 테스트 성공으로 세지 않는다. 캐시 경로는 공유 저장소나 다른 환경의 필수 경로가 아니다.
일반 CI는 Playwright의 `install --with-deps chromium --only-shell`로 런타임을 준비한다.

## 남은 한계

- 실제 학교 SSO 경유 접속·Windows 실기기·운영 HTTPS Secure 쿠키는 이 검증에 포함하지 않았다.
- 로그인 제한은 단일 프로세스 메모리로 재시작/다중 인스턴스에 공유되지 않는다. 신뢰 프록시 실제 IP는 A12에서 확정한다.
- 예약/룸/제한 기능의 전체 E2E는 A11 이후 범위다. A04 PR#8과 App/lock은 통합 시 재검증한다.
- 브랜치 보호 필수 검사 등록은 관리자 확인이 필요하며 CI 성공과 별도다. 고유민의 실제 승인 전 병합하지 않는다.
- Gradle은10 호환성 관련 기존 deprecated 경고, JVM은 테스트 에이전트 CDS 경고가 남는다. 테스트 실패/skip으로 숨기지 않았다.

## 최종 로컬 결과

| 실행 시각 UTC (2026-12-07) | 명령 | 실제 결과 |
|---|---|---|
| 07:54~07:55 | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | 62 PASS, failure/error/skip0. 기존44 + auth API8/제한4/관리명령6. 실행 JAR 생성 |
| 07:54~07:55 | frontend에서 `npm ci --no-fund`, `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | Node4 + Vitest11 PASS/skip0, 타입/린트/빌드 PASS |
| 07:50경 | `python3 backend/scripts/verify_compose.py` | 정상 준비·DB 로그 값 미노출·기존 볼륨 암호 불일치 감지 3개 PASS. 자신이 만든 임시 프로젝트/볼륨만 정리 |
| 13:51~13:52 | 사용자 캐시 FONTCONFIG_FILE/LD_LIBRARY_PATH로 `python3 backend/scripts/verify_auth_e2e.py` | 실제 DB/JAR/Vite/Chromium에서 데스크톱 관리 JVM·데스크톱 일반·모바일 일반 3 PASS/skip0 |
| 최종 문서 정리 시 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -q`, `git diff --cached --check` | OpenAPI20 operations/23 schemas/16 계약 사례·링크 PASS, PR경로 규칙7 PASS, whitespace PASS |

관리 명령 통합 검증은 자동 계정 생성 없음·반복 최초 명령 거절·기존 USER 승격 재사용 방지·운영자 인증·동시 최초생성
1건 성공·동시 강등 뒤 ADMIN1명 유지·감사 실패 전체 롤백·같은 역할 변경의 무변경을 포함한다.
HTTP 검증은 정규화/Unicode DB 기준·암호 바이트 경계·role 삽입 거절·동시 가입1건·401/403 분리·
5회 실패/6번째429·임의 XFF 무시·세션 ID 변경·이전 CSRF/로그아웃 쿠키 무효화·권한 버전 철회를 포함한다.

## 최종 리뷰와 원격 확인 경계

독립 검토자의 첫 실행은 사용량 제한으로 완료되지 않았다. 사용자 재개 후 다시 읽기 전용 리뷰를 수행했고
코드·계약·현재 XML62개 합산·diff/실행기 구문을 확인하여 Critical/Important/Minor로 보고할 결함이 없다고 회신했다.
이 리뷰를 고유민 승인으로 세지 않는다. 독립 검토자가 전체 DB 테스트를 새로 실행했다고도 기록하지 않는다.

Git 작성자는 송원진/raccoon0120-swj로 확인했고 staged52개 파일의 개인 AI설정/환경파일 제외 및 비밀 패턴 검사를 통과했다.
기존 미추적 A02 초안·Jupyter 체크포인트는 보존했다. V001~V004와 backend 의존성 lock은 변경하지 않았다.
원격 CI는 PR 생성 후 같은 head에서 별도로 확인하고 결과를 PR 본문과 작업 보고에 남긴다.

## PR #10 리뷰 반영·룸 통합 재검증 — 2026-12-15 UTC

고유민의 [수정 요청](https://github.com/goyoomin/study-room-reservation-system/pull/10#pullrequestreview-6334148814)을
원본 PR에서 실제 PostgreSQL·HTTP로 확인했다. 새 `securityProblemIncludesRequiredFieldsWithoutQueryString` 검사는
`$.type` 경로의 `PathNotFoundException`으로 먼저 실패했다. 공통 `ProblemWriter`에 `about:blank` 타입을 명시한
수정 커밋 `246b2f6`에서 인증 HTTP 9건이 통과했다.

공통 HTTP 단언은 type/title/status/detail/instance/code/message/fieldErrors/traceId를 함께 확인한다.
기존의 잘못된 입력 400, 미인증·인증 실패 401, CSRF·권한 부족 403, 이메일 중복 409, 요청 제한 429와
세션 철회 응답에도 같은 검사를 적용하며 HTTP 상태·오류 코드·민감정보 미노출 검사를 유지한다.
쿼리 문자열이 instance 및 본문에 포함되지 않는 검사도 추가했다.

dev `243af0b71fd2f5f7efbb1cb86ff41f48d3b41fc6`를 개인 브랜치에 반영했다. 보안·README·package/lock·App·Vitest의
6개 충돌 파일에서 양쪽 기능을 보존한 통합 커밋은 `68ca8684018b3be08cff735c7bb7eebdf6209c2f`다.
서버 세션·CSRF·권한 철회와 공개 룸 GET, 단일 QueryClientProvider 및 인증/룸 라우트를 유지했다.
최신 dev lock을 기준으로 npm을 실행해 기존 고정 의존성을 유지하고 A03의 React Hook Form만 추가했다.
룸 모의 응답을 `/auth/me`와 분리했으며, 초기 통합의 Vitest 5건 실패를 보완한 뒤 기존 단언을 모두 통과했다.
공개 가용성 GET을 막던 과거 골격 기대값은 미인증 운영 API 차단 검사로 바꿨다.

### 실제 브라우저 추가 검증에서 발견한 문제

단순 인증 3건은 통과했지만, 실제 룸→인증→룸→내 계정을 이동하는 새 데스크톱·모바일 2건은
상단 메뉴가 비로그인 상태로 남아 실패했다. 로그인/로그아웃의 `client.clear()`가 구독 중인 회원 쿼리도 제거해,
새 계정 화면과 기존 상단 메뉴가 다른 쿼리를 보던 문제다. 화면 테스트에서도 두 전환의 메뉴 갱신 실패를 재현했다.

`replaceSession`은 진행 중 쿼리를 취소하고 회원 쿼리 구독을 유지한 채 결과를 교체하며, 다른 쿼리와 mutation 캐시는
제거한다. 이전 계정 예약 캐시 제거 단언도 유지한다. 수정 커밋 `9573f634f2397ae4020b1e54d3fcc6f9350212a8`에서
같은 브라우저 5건이 모두 통과했다. 새 브라우저 검사는 격리된 임시 DB에만 가상 룸을 넣으며 실제 개발 DB를 사용하지 않는다.

### 실행 환경과 결과

Linux ARM64, Java 21.0.13.1+2/Gradle 9.9.3/Boot 4.1.3, Node 24.22.2/npm 11.19.1,
전용 Rootless Docker, 고정 PostgreSQL 17.12, Playwright 1.65.2/Chromium 159.
Docker 접속 및 Chromium 라이브러리·폰트는 로컬 환경변수로 지정했다. 기존 서버·미리보기는 유지했다.

| 시각 UTC | 명령/소스 | 실제 결과 |
|---|---|---|
| 04:25 | 실제 HTTP의 누락 type 회귀 → 보완 후 AuthApiTest | 먼저 1건 실패, 보완 후 인증 9건 성공 |
| 04:28:48~04:29:34 | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain`, `68ca868` | 실제 PG 포함 85건 성공, 실패·오류·skip 0, JAR 생성. 이후 Java 제품·테스트·서버 의존성 변경 없음 |
| 04:30~04:32 | `python3 backend/scripts/verify_auth_e2e.py`, `3f8a198` | 기존 인증 3건 성공·새 룸 이동 2건 실패. 실패를 숨기지 않음 |
| 04:32~04:33 | 메뉴 회귀 단언 추가 → 캐시 전환 보완 | 수정 전 로그인/로그아웃 2건 실패, 최종 Node 4 + Vitest 18 성공 |
| 04:33 | frontend의 `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | 모두 성공. 중간 회귀 테스트의 잘못된 타입 옵션은 제거 후 재검증 |
| 04:33~04:34 | `python3 backend/scripts/verify_auth_e2e.py`, `9573f63` | 실제 DB/JAR/Vite·Jupyter 하위 경로·별도 관리 JVM·데스크톱/모바일 5건 성공, 19.1초 |
| 04:34 | `npm run test:browser -- --workers=1` | 모의 API의 320/375/1280px 룸 목록·상세 6건 성공 |
| 04:34 | `python3 backend/scripts/verify_compose.py` | 정상 DB·오류 로그 값 미노출·기존 볼륨 암호 불일치 감지 3건 성공 |

`integration-test`에 기존 실제 E2E 5건 뒤 모의 룸 반응형 6건 실행을 추가했다. 타입·문서 검사와 CI 구성 확인은
문서 정리 후 다시 수행하며, 원격 CI 결과는 push 후 같은 head를 확인해 PR 답신에 기록한다.
실제 학교 SSO·Windows 실기기·운영 HTTPS는 미실행이다. 고유민 재승인·PR 병합·배포는 수행하지 않는다.
