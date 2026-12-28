# A07-3 예약 생성 검증 기록

작성·실행 송원진. 아래 초기 기록은 당시 상태이며 최신 통합 결과는 마지막 절을 따른다. 최초 기준 origin/dev243af0b, 브랜치 wonjin/feature-a07-reservation-create.
선행 PR #10/#12/#17/#19는 개인 브랜치에 원본 커밋/작성자 보존 merge했으며 상대 승인·dev 병합 완료로 표시하지 않는다.
API 제품9909a5a, 실제 DB 경합/오류 보완2052963, 첫 화면 제품469ae7000d50892dae38073a5a7d0ca77ecea21b.
독립 검토에서 발견한 화면2건을 보완한 최종 제품 SHA는 `53f70c2c01a77dcb75c1f30f444501883ac27631`다. 이후 제출 기록 커밋은 문서만 변경한다.

## 환경

2026-12-15 UTC, Linux ARM64/Jupyter, Java21.0.13.1+2/Gradle9.9.3/Boot4.1.3,
Node24.22.2/npm11.19.1, 전용 Rootless Docker29.6.2/Compose5.2.0,
PostgreSQL17.12 고정 digest, Playwright1.65.2/대응 Chromium159.
Docker 접속과 Chromium 의존성·폰트는 사용자 캐시/로컬 환경변수로 지정했다. 시스템 패키지·운영 DB는 변경하지 않았다.

## 실제 실행 결과

| 시각 UTC | 명령/검사 | 실제 결과 |
|---|---|---|
| 04:45경 | 선행 통합 기준 `clean test bootJar`, frontend npm ci/test/typecheck/lint/build | 성공. 선행 통합 adade3c |
| 04:47~04:48 | 실제 PG HTTP 생성 테스트 | 구현 전201 불일치 실패 → API 구현 후 성공, 입력/시간/권한 포함29건 성공 |
| 04:49~04:51 | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | 211건 성공, 실패/오류/skip0, JAR 생성 |
| 04:53~04:56 | 실제 PG 경합·INSERT 제약·DB 실패 테스트 | 44건 중 처음3건 실패 → 구조화 PG 제약 판정과 일시 오류 구분 보완 후44건 성공 |
| 04:56~04:58 | 지연 commit 실패 검사 및 전체 `clean test bootJar` | 지연 실패500·최종 DB0행 확인, 전체227건 성공, 실패/오류/skip0·JAR 생성 |
| 05:00~05:05 | frontend `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | 모듈 부재 실패를 본 뒤 구현. 최종 Node4+Vitest40 성공, 타입·린트·빌드 성공 |
| 05:05경 | `python3 backend/scripts/verify_auth_e2e.py` | 실제 PG/JAR/Vite/Jupyter경로/Chromium desktop·mobile11건 성공27.0초. 예약 전용룸 최종 ACTIVE2건·회원2명, 중복 추가 저장 없음 |
| 05:06경 | `npm run test:browser -- --workers=1` | 모의 API의 320/375/1280px 룸 목록·상세6건 성공2.4초 |

중간 TypeScript 생성자 문법이 기존 erasableSyntaxOnly와 충돌한 것은 명시 필드 대입으로 수정한 뒤 타입 검사를 재실행했다.
Gradle10 예정 제거·테스트 JVM CDS·Playwright 색상 환경변수 경고는 남아 있으며 오류/skip으로 숨기지 않는다.

## 검증한 동작

- 실제 세션/CSRF, 본인 ID 강제, ADMIN도 같은 정책, 문자열 BIGINT·오프셋·unknown/coercion 필드 거절.
- 서버 공통 정책·Clock, 인접/겹침·기본/마지막날·최대 길이, 비활성·없는 룸·정원·취소/해제 제외.
- 같은 룸2/10 HTTP 동시 요청에서201 정확히1, 나머지409, DB 활성1행/겹침0.
- 다른 회원·다른 룸 병렬 성공, 같은 회원 다른 룸은201 하나/회원409 하나.
- 실제 pg_blocking_pids로 잠금 대기를 관찰한 뒤 시간/룸 상태/정원/제한 변경 commit → 최신 값 재검증.
- 실제 행 잠금 timeout503. 예약 INSERT 전 테스트 전용 trigger가 다른 활성행을 넣어 실제 룸/회원 배타 제약을 위반시켰을 때409와 전체 rollback0행.
- 지연 제약 trigger로 commit을 실패시켜 거짓201·부분 저장이 없음을 확인. 알려지지 않은 제약/예상 밖 DB 오류는500.
- 40P01 HTTP 분류는 테스트 전용 PostgreSQL 오류 trigger로 확인했으며 실제 데드락 재현은 기존 공통 잠금13건의 별도 검증이다.
- 기본/변경 정책의 연속 종료 시간, 인원·중복 클릭, CSRF/문자열 응답 검증,401/409, POST 응답 유실 시 자동 재전송 금지.
- 성공 후 정책 날짜 갱신에도 결과 보존·로그아웃 후 폐기, 실제 DB의 예약 완료·중복409·가용 슬롯 제외·375px 화면.

## 남은 경계

잠금 하의 상태/정원/제한 경합은 A06/A10 HTTP API가 아니라 해당 쓰기 계약을 지키는 별도 트랜잭션 fixture다.
A08 실제 조회/취소·A06/A10 실제 운영 API와의 전체 제품 경합, 운영 HTTPS·학교 SSO 경유·Windows 실기기는 미실행이다.
멱등키·예약 수정은 MVP 제외다. 응답 유실 시 확정/실패를 단정하지 않고 운영자에게 확인하도록 안내한다.
실제 개인정보 대신 가상 데이터와 격리된 DB를 사용했다. 기존 개발 DB·미리보기 서버를 보존했다.
독립 최종 검토·최신 head 원격 CI·상대 승인 상태는 제출 시 후속 기록하며, 운영 배포·PR 병합은 수행하지 않는다.

## 독립 최종 검토와 수정 — 05:10~05:17 UTC

새 컨텍스트 검토자가 소스·XML227건·기존 로그·Query Core 메모리 동작을 읽기 전용으로 확인했다.
전체 서버/브라우저를 다시 실행한 리뷰라고 기록하지 않는다. Critical0/Important2/Minor0이며 상대 승인을 대신하지 않는다.

1. 자동 가용성 조회 중 폼 unmount로 종료 시간·인원이 초기화됨: 지연된 같은 슬롯 재조회에서 기존 입력과 POST 본문을
   유지하는 테스트를 먼저 작성해 실패를 확인했다. 캐시 데이터의 선택과 폼을 유지하고 재조회 동안 신청만 막는다.
   신청 중 자동/포커스 재조회도 중지한다. 실제 최신 응답에서 사라진 선택은 기존 규칙대로 폐기한다.
2. 201 후 룸 재조회503/404에서 확정 번호가 숨겨짐: 두 실패 응답 테스트가 먼저 실패했다. 본인·룸과 일치하는 확정 결과를
   룸 조회 성공 조건 밖에서 표시하고 갱신 실패는 별도로 안내한다. 로그아웃/다른 회원/룸 이동 시 폐기 조건은 유지한다.

수정 전 새3건 실패 → 수정 후 Node4+Vitest43·타입·린트·빌드 성공, 실제 PG/JAR/Jupyterprefix Chromium11건 재실행 성공25.0초,
최종 DB 활성 예약2건/회원2명·중복 추가 저장0 확인. 서버 Java·테스트는2052963 이후 변경하지 않았다(전체227건 성공).
한 번의 수정 패스로 처리했고 재리뷰 에이전트는 추가하지 않았다.

후속 A08 조회/취소·A06/A10 실제 관리 API 경합, 멱등 키, 학교 SSO/Windows/운영 HTTPS, 선행 원격 승인·병합·배포는
검토자가 범위 밖으로 둔 항목이다. 담당 기능·후속 검증이 필요하다는 판단을 유지하고 완료로 표시하지 않는다.

별도 미리보기는 기존 서버와 분리한 가상 DB/포트에서 실행했다. 초기 보조 스크립트는 전체 페이지 캡처 직후 클릭에서
submit 이벤트가 발생하지 않아 실패했으며 성공으로 세지 않았다. 캡처를 완료 결과 이후로 분리한 진단 흐름은 실제
submit→POST201→DB저장·375px/1280px 결과·JS오류0을 확인했다. 실제 E2E11건은 캡처 보조 흐름과 별도로 모두 통과했다.

## 최신 선행 통합 회귀 — 2026-12-18 UTC

송원진 실행. 기존 예약 미리보기 worktree/head49eb065에서 JVM/Vite가 실행 중이어서 별도 동기화 공간을 사용했다.
관리형 worktree 생성은 task cwd가 Git 저장소가 아니어서 실패했다. 생성경로가 반환되지 않은 것을 확인한 뒤 기존 cache 경로 선호에 따라 수동 worktree로 격리했다.
기준선: 기존49eb065의 실제PG 예약API45건 성공(실패/오류/skip0·32.72초/exit0), 새 npm ci와 Node4+Vitest43 성공.

통합 기준은 dev `c218ec97bd9d17610fe3bf64d0fa4a6bfff2ba94`, PR17 `b3c8195fec71cd548eb8fa29293c43e01067e29d`, PR19 `00acc193304a5661f9021ecd8683d1ef8a564c5b`이다.
검증 제품 SHA: `0a806e81a789fb08b0d97b29dfca906551ae4774`.
dev 충돌8개는 이미 반영한 인증 원본886/ancestor/incoming5개를 대조해 기존 예약·가용성 변경을 보존했다. PR17은 문서3개만 통합했다.
PR19 충돌6개에서도 예약 폼·확정결과 보존과 모바일booking·E2E11개 실행기를 유지했다. 협업 문서는 양쪽 이력을 모두 보존했다.
서버 실행코드·직접 의존성·서버lock·Flyway는 기존PR21과 같다. 비문서 변경은 로그인 중앙정렬1행·기존운영경로401단언1개·frontend lock이다.
간접 tinyexec1.4.0→1.5.1, tldts/tldts-core7.6.4→7.6.6은 PR19의 원래 잠금 파일과 맞춘 것이다. 전체파일·package버전맵 일치와 npm 오프라인 잠금파일 검증 후 새 npm ci를 수행했다.

### 로컬 서버 검사: 실패와 분리 재검증

| 시도 | 명령/조건 | 실제 결과 |
|---|---|---|
| 첫 전체 실행 | `./backend/gradlew -p backend clean test bootJar --max-workers=2 --no-daemon --console plain` | FAIL·260.95초/exit1. DB 연결리셋과 native thread EAGAIN 반복 후 자기 테스트JVM만 종료. 전체완료/성공으로 세지 않음 |
| 원인 조사 | 임시PG 준비·별도JDBC SELECT·자원 상태 | 임시PG는 준비상태/OOMfalse였으나 별도JDBC도 Connection reset. native thread·셸fork EAGAIN 확인. 정확한 호스트 상위 자원한도 원인은 미확정 |
| 컨텍스트 한도 적용 전체 실행 | 같은 명령, 로컬 JAVA_TOOL_OPTIONS에 `-Dspring.test.context.cache.maxSize=1` 추가 | FAIL·67.77초/exit1. XML226 중225성공/초기화실패1/오류skip0. JpaMappingTest PG가 RootlessKit127.0.0.1:32770 bind중복으로 기동실패 |
| JPA만 새 임시DB 재검증 | `./backend/gradlew -p backend test --tests '*JpaMappingTest' bootJar --max-workers=2 --no-daemon --console plain`, 같은 로컬캐시한도 | PASS2·실패/오류/skip0·9.09초/exit0 |

두 번째 실행의 정상225건에는 실제 세션·권한, 예약HTTP 동시2/10건, 동일회원 다른룸, 배타제약, 잠금timeout, rollback·commit실패를 검증하는 예약API45건이 포함된다.
JPA2건을 합치면 기능 검사227건을 분리 실행으로 확인했지만 **로컬 전체 단일 명령이 성공한 것으로 기록하지 않는다.** 두 실패의 raw로그/XML·진단과 후속 결과를 구분해 보관했다.
제품 코드나 CI 검사를 완화하지 않았고 캐시한도는 로컬테스트에만 적용한다. 일반 설정의 전체검사는 같은최종head의 원격CI에서 실제확인 후 이슈20에 기록한다.

### 프론트·실제 예약 브라우저·문서

| 검증 | 명령/범위 | 실제 결과 |
|---|---|---|
| 프론트 독립설치·테스트 | `npm ci --no-fund`, `npm test` | PASS Node4+Vitest43·각exit0 |
| 타입·린트·빌드 | `npm run typecheck`, `npm run lint`, `npm run build` | 각각 PASS·exit0 |
| 실제 인증/룸/가용성/예약 | `python3 backend/scripts/verify_auth_e2e.py` | PASS11·24.5초·실제PG/JAR/Jupyter경로Vite/Chromium, 최종ACTIVE2/회원2/중복추가저장0 |
| 모의 반응형 | `npm run test:browser -- --workers=1` | PASS6·2.4초·실제검사후순차실행 |
| Compose | `python3 backend/scripts/verify_compose.py` | PASS3·정상/행값차단/잘못된암호구분 |
| 문서/명세·PR규칙 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v` | PASS20동작/23스키마/16계약·규칙7 |

환경: LinuxARM64/Java21.0.13.1+2/Gradle9.9.3/Node24.22.2/npm11.19.1/고정PG17.12/Playwright1.65.2.
개인 Docker 소켓·CPU2/worker2와 기존 브라우저 라이브러리/폰트 캐시를 사용했다. Gradle10예정제거·JVM CDS·색상환경 경고를 무경고성공으로 숨기지 않는다.
실제 명령별 시작/종료·제품SHA·exit code·환경차이는 로컬 검증 영수증에 남겼다. 새 독립리뷰를 파견했다고 기록하지 않으며 기존 확정결과 회귀3개를 포함한 프론트suite를 다시 실행했다.

### 기존 미리보기 보존과 복구

원래 예약 미리보기 worktree/head49eb065는 clean으로 보존했고 예약 미리보기 metadata도 변경하지 않았다.
검증 뒤 기존 admin 미리보기는 HTML200/API health503이었다. DB 컨테이너가 2026-12-18 05:49:14 UTC에 exit255/OOMfalse로 중지된 상태를 확인했다. 중지의 근본 원인은 확정하지 않았다.
동일 컨테이너·기존 볼륨만 다시 기동하고 재할당된 DB 포트에 맞춰 기존 admin 백엔드를 동일 JAR/설정으로 재기동했다. UI URL·프론트 프로세스는 유지했다.
재기동 전후 회원3개의 전체행 해시가 같고 비밀번호·역할을 변경하거나 seed/복원하지 않았다. 복구 후 UI/health 모두200이다.
원본 미추적8개·다른worktree·개발/운영DB·호스트서비스를 변경하지 않았다. admin 백엔드 재기동으로 기존 브라우저 세션은 다시 로그인해야 할 수 있다.

PR10/12 실제승인·병합은 확인됐지만 PR17/19는 승인·병합대기이므로 PR21 DRAFT를 유지한다.
A06/A08/A10 실제API와의 제품경합·전체A07/A11·학교SSO/Windows/운영HTTPS는 별도다. 자기승인·PR병합·배포는 수행하지 않았다.

## 2026-12-19 최신 dev·PR19 충돌 해소 검증

기준은 기존 PR21 afcad9b466c20c1ce7aa01a836ed80dfcc2b1bf5다.
PR19 최신29d09151cef74fa036ef5a34bdefc4f18deff44a가 dev7da841ac8f8432a4e550fb2c81180a128f77f1ec를 포함함을 확인했다.
원본 merge f1798803ba93272899937e1eec4c5f8aa47a056b로 두 선행을 함께 반영했다.
협업 문서1곳만 충돌했으며 양쪽 고유 기록은 보존하고, 본문이 완전히 같은 PR17 두 절은 중복 한 복사만 정리했다.
병합 전후 비문서 전체 파일을 대조해 실행 코드·전체 테스트·CI·의존성/lock·Flyway가 afcad9b와 동일함을 확인했다.
새 문서 갱신은 별도 커밋이며 아래 제품 검증 소스는 f179880이다.

| 요구/검사 | 실제 실행과 결과 | 상태 |
| --- | --- | --- |
| 서버 전체·실제 PostgreSQL | clean test bootJar227건/실패·오류·skip0, BUILD SUCCESSFUL1m10s, exit0 | PASS |
| 프론트 독립 설치·전체 검사 | 새 npm ci, Node4+Vitest43, 타입·린트·프로덕션 빌드 각각 exit0 | PASS |
| 실제 인증·룸·가용성·예약 | PG/JAR/Jupyter Vite/Chromium11건24.9s, 전체 명령31.18s/exit0, 최종ACTIVE2/회원2/중복추가저장0 | PASS |
| 모의 API 반응형 | 룸 목록·상세320/375/1280px6건2.3s, 명령exit0 | PASS |
| Compose | 임시 프로젝트의 실제 DB 준비·오류 입력 비노출·암호 불일치3건, exit0 | PASS |
| 명세·문서·PR 경로 | OpenAPI20동작/23schema/16계약과 PR 규칙7개 | PASS |

실행일은2026-12-19 UTC, LinuxARM64/Java21.0.13.1+2/Gradle9.9.3/Node24.22.2/npm11.19.1/
PostgreSQL17.12/Playwright1.65.2·Chromium159다.
로컬 서버 명령은 CPU2·worker2·Spring test context cache1을 환경변수로 명시했다.
실행 환경의 Docker 소켓·브라우저 라이브러리/폰트 경로는 소스에 하드코딩하지 않았다.
원격 CI는 일반 서버 설정의 전체 명령과 실제11개·모의6개 단계를 새 최종 head에서 별도로 확인한다.

### 중간 종료와 최종 실행의 구분

첫 묶음 실행은 실제 Playwright11개24.4s와 DB2|2까지 출력된 뒤 상위 실행 셸이143으로 종료됐다.
뒤따를 모의 브라우저·Compose는 그 실행에서 시작되지 않았다. 첫 묶음의 전체 성공이나 exit0으로 기록하지 않는다.
종료 원인은 확정하지 않았으며 당시 Docker 접속은 정상, 조회한 cgroup PID/OOM 제한 이벤트는0이었다.
같은 제품 소스/원본 실행기를 독립 프로세스로 다시 실행해 실제11개·최종DB2|2와 exit0을 확인했다.
모의6개와 Compose3개도 순서대로 각각 exit0을 수집했다. 테스트의 retries0이나 단언/시간 정책/검사 강도는 변경하지 않았다.
첫 로그와 후속 명령별 시작·종료 시각, 소요 시간, exit code를 분리 보관했다.

PR17의 실제 승인·병합은 완료돼 이전 날짜의 대기 기록은 해소됐다.
PR19의 상대 승인·실제 dev 병합은 남아 PR21은 초안으로 유지한다.
A06/A08/A10 실제 API와의 제품 경합·전체 A11/A12 수용·운영 배포는 이번 동기화 범위가 아니다.
기존 미리보기의 소스·프로세스·계정·다른 worktree와 루트 미커밋을 보존하며 새 독립 검토를 수행했다고 기록하지 않는다.


## 2026-12-21 PR19 실제 병합 후 최신 dev 재검증

실행자 송원진. 실행 구간 2026-12-21T15:03:01.385013+00:00 ~ 2026-12-21T15:05:17.252428+00:00.
제품 검증 SHA는25c5e2069b60c76a0c1cdf2c23ebb27f4b1cf41a이며, 최신 dev effc8ce00c88560a1ae53ed020c56aea29d5346d를 부모로 포함하는 원본 merge다.
기존 PR21/head15ec2c0과 병합 직후 전체 tree가 같음을 git diff로 검증했다. 이후 변경은 현재 상태 안내·협업 이력·이 검증 문서뿐이며 실행 코드·테스트·CI·의존성/lock·Flyway는 불변이다.

### 충돌 해결 근거

PR19 원본29d0915가 기존 PR21의 ancestor이고 squash 병합된 dev effc8ce와 전체 tree가 동일함을 확인했다.
충돌5개 파일 중 실행기/Playwright 설정/가용성 패널/룸 상세는 incoming blob이 이미 반영한 원본과 같아 기존 예약 폼·확정 결과·모바일 booking·최종 DB 단언을 유지했다.
협업 문서의 incoming 모든 절이 기존 본문과 동일하게 포함됨을 대조했다. 양쪽 고유 기록과 이전 날짜의 실제 결과는 삭제하지 않는다.

### 실제 명령과 결과

| 검증 | 명령 | 실제 결과 |
|---|---|---|
| 실제 PostgreSQL 전체 서버 | `./backend/gradlew -p backend clean test bootJar --max-workers=2 --no-daemon --console plain` | PASS227·실패/오류/skip0·70.95초·exit0 |
| 독립 프론트 의존성 설치 | `npm ci --no-fund` (frontend/) | PASS·exit0 |
| 프론트 테스트 | `npm test` (frontend/) | PASS Node4+Vitest43·exit0 |
| 타입·린트·빌드 | `npm run typecheck`, `npm run lint`, `npm run build` (frontend/) | 각각 PASS·exit0 |
| 실제 PG/JAR/Jupyter 경로 예약 화면 | `python3 backend/scripts/verify_auth_e2e.py` | PASS11·24.4초·전체명령30.70초·exit0 |
| 모의 API 반응형 회귀 | `npm run test:browser -- --workers=1` (frontend/) | PASS6·명령2.72초·exit0 |
| 격리 Compose 자격증명 | `python3 backend/scripts/verify_compose.py` | PASS3·13.43초·exit0 |
| 명세·문서 | `python3 scripts/validate_docs.py` | PASS20동작/23스키마/16계약 |
| PR 경로 규칙 | `python3 -m unittest discover -s scripts/tests -v` | PASS7·exit0 |

서버 XML의 tests/failures/errors/skipped를 실제 집계했다. Playwright는 데스크톱·모바일에서 로그인·가용성·예약 성공/중복 거절을 검증했고, 실제 최종 DB는 전용 룸의 ACTIVE2건/서로 다른 회원2명으로 일치했다. 모의 화면 검사는 실제 API 검사를 대체하지 않는다.
환경은 Linux ARM64/Java21.0.13.1+2/Gradle9.9.3/Node24.22.2/npm11.19.1/고정PG17.12/Playwright1.65.2/Chromium159다. 개인 Rootless Docker29.6.2와 기존 브라우저 라이브러리/폰트 캐시를 사용했다.
로컬 서버 전체검사에는 자원 제한을 위한 `JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1'`을 적용했다. 코드·CI의 검사 강도는 완화하지 않았으며 일반 설정의 서버 전체 실행은 같은 최종 head의 원격 CI에서 별도로 확인한다.
Gradle10 예정 제거·JVM CDS·색상 환경 경고는 로그에 보존한다. 이번 로컬 검증 명령은 모두 첫 실행에서 exit0이었다. 이전 날짜의 실패와 재실행 이력은 당시 기록으로 그대로 남긴다.

### 범위와 남은 확인

PR10/12/17/19는 실제 dev 병합 완료다. PR21은 상대 검토·승인과 A06 실제 상태/정원 변경 HTTP 경합 등 후속 통합 확인을 위해 초안으로 유지한다.
A06/A08/A10 실제 API 경합·전체 A11/A12 수용·운영 배포는 이번 동기화에서 실행하지 않았다. 기존 미리보기 소스·계정·다른 작업폴더·루트 미커밋은 보존한다.
최종 문서 커밋에서 명세/문서 검사를 다시 실행하고, 개인 출발 브랜치에 일반 push한 뒤 동일 head CI5와 실제 단계/로그 결과를 PR21 및 이슈20에 기록한다. 새 독립 리뷰·자기 승인·PR병합·운영 배포를 수행했다고 기록하지 않는다.


<!-- pr21-dev-integration-20261224 -->
## 2026-12-24 A06·A08 병합 후 최신 dev 통합

기능 검증 소스 `118cd196bacafc7ea7707be25f82824191b45a13`. 최신 dev `f1f3077`에서 새 개인 브랜치를 만들고 기존 PR21 `e8a950f`를 원본 merge `d5abcbe`로 통합했다. 기존 예약·운영 미리보기 소스와 계정은 작업 중 보존한다. 별도 source worktree에서만 수정하고 이전 커밋의 검증을 현재 결과로 소급하지 않는다.

공통 인증 메뉴·모바일 설정·협업 문서3곳을 해결해 예약 시안·룸 관리·내 예약의 실제 경로와 단일 QueryClientProvider·세션 가드를 유지했다. 양쪽 부모와 이전5764 협업 문서의 모든 비어 있지 않은 행이 보존되는지 대조했다. 서버 제품·API·의존성 버전/lock·Flyway는 양쪽 원본 그대로이며 새로 변경하지 않았다. A09의 화면/API는 가져오지 않았다.

### 실패 재현과 보완

생성 성공 뒤 빈 내 예약 목록이30초 캐시로 재사용되는 회귀를 추가해 실제 새 예약 ID 대신 빈 배열이 읽히는 실패를 확인했다. `['my-reservations', memberId]`를 무효화하도록 수정한 뒤 전체 프론트 검사를 통과했다. A06 실제 브라우저 회귀의 옛 제목 선택자는 통합된 시안 제목으로 맞추고 기존 서버·DB 단언을 유지했다. 같은 사용자 세션에서 빈 내 예약→생성201→내 예약 상세→취소→취소 상태 GET200→가용 슬롯 복원을 PC·모바일로 검증한다.

첫 로컬 서버 실행은67개 중62성공/5실패였다. 예약 생성45개는 통과했으나 이후 Docker 소켓 소실과 DB 연결 EOF로 일부 테스트와 컨테이너 초기화가 실패했다. 같은 시점의 추가 Java 버전 확인 명령도 VM 스레드 EAGAIN으로 실패했으므로 환경 확인 성공으로 기록하지 않는다. cgroup OOM kill은0이었지만 중단의 호출 주체와 근본 원인은 확정하지 않았다. 원시 로그·XML을 보존했다.

개인 Docker 소켓 연결과 서버29.6.2 응답이 다시 정상임을 확인한 뒤 코드 변경 없이 순차 재실행했다. 로컬 DB 검사가 다시 성공했다고 해서 호스트 환경의 중단 원인을 해결했다고 판단하지 않는다. 호스트 서비스 재시작·기존 서버 중지로 자원을 확보하거나 실패 테스트를 건너뛰지 않았다.

### 실행 결과

- Linux ARM64, Java21, Node24.22.2, 고정 PostgreSQL17.12, Gradle Wrapper, Playwright/Chromium.
- 기준선 최신 dev: fresh npm ci, Node4+Vitest58·타입·린트·빌드 성공.
- 통합 후 기존80개 회귀 성공, 캐시 보완 후 Node4+Vitest81·타입·린트·빌드 성공.
- 서버 재실행: `./backend/gradlew -p backend test --tests 'com.studyroom.room.admin.*' --tests 'com.studyroom.reservation.mine.*' --tests 'com.studyroom.reservation.cancel.*' --tests 'com.studyroom.reservation.create.ReservationCreateApiTest' bootJar --rerun-tasks --no-daemon --console plain --max-workers=1`. 단위 및 실제 PostgreSQL/API를 포함한86개, 실패·오류·skip0. 서버 전체 suite 재실행으로 표현하지 않는다.
- 해당 검사 프로세스만 CPU2·Gradle worker1·`JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1'`·Gradle heap256m/metaspace192m을 사용했다.
- `python3 backend/scripts/verify_auth_e2e.py`: 실제PG·실행JAR·Jupyter 경로 Vite·Chromium17개 성공(1.2분), 예약 전용룸 최종ACTIVE2건·서로 다른 회원2명·중복 신청 추가 저장 없음.
- `npm run test:browser -- --workers=1`: 모의 브라우저15개 성공. 실제 서버 검사로 표현하지 않는다.
- `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v`: 문서/API 계약·PR 경로7개 성공.
- 추가 독립 리뷰 agent를 파견한 것으로 기록하지 않는다. 충돌의 양쪽 원문·공통 라우트·권한·현재 Query 키를 직접 대조하고 실행 검증했다.

명령의 전체 인자·실행 시각·소스·종료 코드와 실패 증거는 로컬 작업 기록에 보관한다. 최종 커밋 필수 CI5개와 일반 설정 서버 전체 검사의 실제 실행은 PR21 검사 탭과 이슈20 최신 기록에서 확인한다. 상대 승인·전체 교차 HTTP 경합·A10·운영HTTPS/학교SSO/Windows 실기기·배포는 별도이며 초안을 유지한다.

순차 재실행 UTC: 2026-12-24T15:57:04.105950+00:00 ~ 2026-12-24T16:00:03.242207+00:00.변경한 프론트 기능 소스는 위118cd19이고 이후는 문서 변경뿐이다.


<!-- a07-room-admin-races-20261224 -->
## 2026-12-24 CC05·CC06 실제 HTTP 경합

실행자 송원진. 기준 HEAD `260bbe65aa7304fc0099042698dc24acd45aa87e`에 신규 `ReservationRoomAdminRaceTest`가 추가된 작업폴더에서 검사했다. 기준 SHA의 깨끗한 소스에 이미 테스트가 있었다고 표현하지 않는다. 최종 테스트 소스는 이 절을 추가한 커밋에 포함한다.
제품 서비스·API·Flyway·의존성/lock·프론트·CI 설정은 기준 HEAD와 같다.

### 대상과 검증 방식

실제 USER/ADMIN 로그인·CSRF·CookieManager를 사용한 두 HTTP 요청으로 예약 생성과 룸 비활성화/정원4→1 변경을 경쟁시킨다. 각 변경의 선행 순서를 바꿔4개 시나리오를 각각3회 반복한다.
고정 Clock은 `2027-01-05T00:00:00Z`, 예약은 서울10:00~11:00/4명이다. 방 생성도 실제 운영 HTTP201을 사용한다. 회원 seed와 테스트 전용 트리거는 외부 사용자 데이터가 없는 별도 Testcontainers DB에만 적용한다.

선행 INSERT/UPDATE를 transaction advisory gate에서 정지한 뒤 `pg_blocking_pids`로 제어 PID→선행 요청 PID→후행 요청 PID의 실제 대기를 확인한다. 후행 쿼리는 rooms에 대한 `SELECT ... FOR UPDATE` 또는 `FOR NO KEY UPDATE`여야 하며 단순 UPDATE/FK 대기를 인정하지 않는다. 세 PID가 서로 다르고 두 HTTP 응답이 미완료인 동안 gate를 해제한다.
최종 HTTP201/200/409 및 Problem 코드, 예약 수/소유자/시간/인원/ACTIVE, 룸 상태·정원, 본인 조회와 운영 감사 로그를 검증한다. 거절된 정원 변경은 룸 행 전체와 감사 수가 변경되지 않아야 한다.

테스트 전용 룸 잠금 제한은15초, 제품 기본값3초는 불변이다. TRUNCATE 전 데이터소스 URL이 해당 컨테이너 URL과 같은지 확인하며, 제어 연결은 try-with-resources로 해제하고 종료 시 비동기 요청·HTTP client·트리거를 정리한다. 서비스 mocking이나 H2·순차 호출로 대체하지 않는다.

### 실제 실행과 결과

환경: Linux ARM64, Java21, Gradle Wrapper9.9.3, 개인 Rootless Docker29.6.2, PostgreSQL17.12 고정 이미지 `postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9`.
각 Gradle 명령은 `--rerun-tasks --no-daemon --console plain --max-workers=1`와 `-Dorg.gradle.jvmargs=-Xmx256m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2`를 사용했다. 검사 프로세스만 CPU2·`JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1'`로 제한했다.

| 검사 | UTC 실행 구간 | 실제 결과 |
|---|---|---|
| 신규 클래스 전체 |16:16:21~16:16:55|12개 PASS, 실패/오류/skip0, exit0|
| 룸 잠금 제거 변형 |16:18:05~16:18:46|비활성화 선행3회 모두 의도한 잠금 대기 관찰 실패, Gradle exit1|
| 원본 복구 후 관련 회귀·bootJar |16:20:42~16:22:10|98개 PASS, 실패/오류/skip0, exit0|
| 문서/API 계약 |16:22:10~16:22:12|PASS, exit0|
| PR 경로 규칙 |16:22:12|7개 PASS, exit0|

신규 focused 명령은 `./backend/gradlew -p backend test --tests com.studyroom.reservation.create.ReservationRoomAdminRaceTest`에 위 공통 옵션을 더했다.
변형은 `RoomWriteLock`의 두 `PESSIMISTIC_WRITE`를 임시 `NONE`으로 바꾸고 `--tests com.studyroom.reservation.create.ReservationRoomAdminRaceTest.deactivationBeforeBooking`만 실행했다. XML3개 모두 동일한 실제 PG 잠금 대기 관찰 assertion 실패임을 확인했으며 환경/인증 실패를 기대 실패로 세지 않았다. `finally`에서 원본 바이트/SHA256 `e47490683ff05d4be98e2d72383bc62e8c01033c927663871a7390b3baa02cac`로 복구했다. 이 변형의 Gradle 실행을 성공으로 기록하지 않는다.

복구 후 회귀 명령은 다음과 같다. 단위 및 실제 PostgreSQL/API를 포함한 관련98개이며 서버 전체 suite로 표현하지 않는다.

```sh
./backend/gradlew -p backend test \
  --tests 'com.studyroom.room.admin.*' \
  --tests 'com.studyroom.reservation.mine.*' \
  --tests 'com.studyroom.reservation.cancel.*' \
  --tests com.studyroom.reservation.create.ReservationCreateApiTest \
  --tests com.studyroom.reservation.create.ReservationRoomAdminRaceTest \
  bootJar --rerun-tasks --no-daemon --console plain --max-workers=1 \
  '-Dorg.gradle.jvmargs=-Xmx256m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2'
python3 scripts/validate_docs.py
python3 -m unittest discover -s scripts/tests -v
```

이 단계는 테스트/문서 변경이므로 기존 화면 미리보기는 교체하지 않는다. 잠금 timeout/데드락503의 기존 검증·예약 취소/운영 제한의 다른 경합·운영HTTPS/실기기·전체 A11/A12 수용은 별도다. 문서 최종 검사와 새 HEAD 원격 CI의 전체 서버/프론트/Playwright 실제 실행은 PR21 검사 탭·이슈20 최신 결과에 기록한다. 사람 승인을 대신하지 않으며 PR21은 초안으로 유지한다.


<!-- a07-a10-http-races-20261225 -->
## 2026-12-25 A07·A10 실제 HTTP 교차 경합

실행자 송원진. 최신 dev `f1f3077`에서 A07 `5479848586f0781cb24c11e9de8c87503490059b`와 A10 `26c7c970c6f3b91169addaff37f8050b3fe20a14`를 원본 merge로 보존한 통합 기준은 `12395ab9654ceaf0009a8857b21e2c3427802d2a`다. 최초 검증 소스는 이 기준에 신규 테스트가 추가된 작업폴더이며 기준 SHA에 이미 테스트가 있었다고 표현하지 않는다.

### 충돌·범위

인증 메뉴·모바일 검사 목록·협업 문서3곳에서 예약 시안과 운영 제한의 양쪽 기능·검사를 유지했다. 협업 문서는 양쪽 부모와 이전5764의 모든 비어 있지 않은 행을 대조했다. 기존 PR21/34 출발 브랜치와 저자 기여·초안·승인 상태는 변경하지 않는다. 통합 기준 이후 제품 서비스/API/적용된 Flyway/의존성·lock은 바꾸지 않는다. 원본 A10의30분/30일 정책과 최신 운영자 재량 확대의 차이는 별도 후속이다.

### 경합과 실패 검출력

`ReservationClosureRaceHttpTest`는 실제 USER/ADMIN 로그인·세션·CSRF·별도 HTTP 요청/DB 트랜잭션을 사용한다. 예약은 서울10:00~11:00/4명, 제한은10:30~11:30/가상 점검이며 Clock은2027-01-05T00:00:00Z로 고정한다.
예약 또는 제한 INSERT에 테스트 전용 advisory gate를 걸고 `pg_blocking_pids`로 제어 연결→선행 INSERT→후행 rooms SELECT FOR UPDATE/NO KEY UPDATE의 세 PID와 대기를 확인한다. 두 응답이 미완료이고 두 테이블 쓰기가 보이지 않는 동안 gate를 해제한다.
예약 선행은201/제한409 CLOSURE_CONFLICT, 제한 선행은201/예약409 RESERVATION_CONFLICT다. 각3회 반복하며 정확한 응답·DB 구간/인원/소유자/상태·룸 행 불변·감사와 ACTIVE 교차 겹침0을 검증한다. 503을409 성공으로 세지 않는다. TRUNCATE 전 컨테이너 URL을 확인하고 제어 연결/요청/client/트리거를 정리한다. 테스트15초 잠금 제한은 제품 기본3초를 바꾸지 않는다.

- focused 명령: `./backend/gradlew -p backend test --tests com.studyroom.reservation.create.ReservationClosureRaceHttpTest --rerun-tasks --no-daemon --console plain --max-workers=1 '-Dorg.gradle.jvmargs=-Xmx256m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2'`.
- UTC 2026-12-25T05:36:51.152119+00:00 ~ 2026-12-25T05:37:21.337366+00:00:6개 PASS, 실패/오류/skip0, exit0.
- RoomWriteLock의 두 PESSIMISTIC_WRITE를 임시 NONE으로 바꾸고 `--tests com.studyroom.reservation.create.ReservationClosureRaceHttpTest.bookingBeforeClosure`를 실행했다. UTC 2026-12-25T05:38:00.739912+00:00 ~ 2026-12-25T05:38:42.674130+00:00:3개 모두 의도한 실제 PG 잠금 대기 assertion 실패, Gradle exit1. 환경·인증 실패를 기대 실패로 세지 않았다.
- `finally`에서 원본 바이트/SHA256 `e47490683ff05d4be98e2d72383bc62e8c01033c927663871a7390b3baa02cac`로 복구했고 src/main diff0을 확인했다. 임시 변형은 최종 커밋에 포함하지 않는다. 이후 회귀 결과는 아래 최종 실행 결과에 기록한다.

검사 프로세스만 CPU2·Gradle worker1·heap256m/metaspace192m·`JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1'`로 제한했다. 실제 PostgreSQL17.12 고정 이미지와 Java21/Gradle Wrapper를 사용하고 H2나 서비스 mock으로 대체하지 않았다. 로컬 전체 서버 suite는 이번에 실행하지 않으며 관련 회귀와 최종 원격 CI 전체 실행을 구분한다.

### 관련 회귀와 초기 화면 실행

복구 후 `--tests 'com.studyroom.reservation.create.*'`로 시간 정책을 포함한103개, 별도 JVM의 `--tests 'com.studyroom.closure.*' --tests 'com.studyroom.room.admin.*' --tests 'com.studyroom.reservation.mine.*' --tests 'com.studyroom.reservation.cancel.*'`로54개와 bootJar가 통과했다. 총157개·실패/오류/skip0이며 서버 전체 suite로 표현하지 않는다. 두 명령에 위 focused 공통 Gradle 옵션을 적용했다.
`npm ci --no-fund`, `npm test -- --maxWorkers=1`, `npm run typecheck`, `npm run lint`, `npm run build`를 frontend에서 실행해 Node4+Vitest87·타입·린트·빌드가 통과했다.

첫 실제 Playwright21개는7성공14실패/exit1이었다. 관리 명령의 spawnSync java EAGAIN, Docker CLI의 cgo pthread_create/SIGABRT, 이후 DB Connection refused와503이 확인됐다. 기존 별도 미리보기 DB도 같은 시각에 exited255/OOMfalse였으나 중단 주체/호스트 원인은 확정하지 않았다. 원시 로그와 실패 캡처를 보존하며 화면/제품 결함으로 단정하거나 전체 통과로 세지 않는다.
Docker 응답 정상 확인 후 코드·단언·시간제한을 바꾸지 않고 테스트 전용 java 런처(동일 Java21 바이너리, ActiveProcessorCount2/UseSerialGC/Xmx384m)와 GOMAXPROCS1을 적용해 순차 재검증한다. 제품/CI 실행 설정은 변경하지 않는다. 재검증·독립 검토·원격 CI 결과는 후속 최종 실행 절에 구분한다.

### 최종 로컬 실행 결과

| 검사 | 실제 결과 | UTC 구간 |
|---|---|---|
| 예약 생성·시간 정책·경합 | 103개 PASS·실패/오류/skip0 | 2026-12-25T05:39:03.258318+00:00 ~ 2026-12-25T05:40:15.472613+00:00 |
| 운영 제한·룸 관리·내 예약/취소 | 54개 PASS·실패/오류/skip0 | 2026-12-25T05:40:15.474679+00:00 ~ 2026-12-25T05:41:12.241624+00:00 |
| 독립 npm ci | PASS | 2026-12-25T05:41:12.343202+00:00 ~ 2026-12-25T05:41:14.804647+00:00 |
| Node4+Vitest87 | PASS | 2026-12-25T05:41:14.804955+00:00 ~ 2026-12-25T05:41:37.300937+00:00 |
| 타입 검사 | PASS | 2026-12-25T05:41:37.301282+00:00 ~ 2026-12-25T05:41:41.630841+00:00 |
| ESLint | PASS | 2026-12-25T05:41:41.631175+00:00 ~ 2026-12-25T05:41:45.020936+00:00 |
| 프론트 빌드 | PASS | 2026-12-25T05:41:45.021280+00:00 ~ 2026-12-25T05:41:49.623573+00:00 |
| 실제 PostgreSQL/JAR Playwright | 21개 PASS | 2026-12-25T05:45:47.646778+00:00 ~ 2026-12-25T05:47:22.887720+00:00 |
| 모의 API Playwright | 15개 PASS | 2026-12-25T05:47:22.888267+00:00 ~ 2026-12-25T05:47:37.199521+00:00 |

원본 복구 후 관련 서버157개·bootJar와 Node4+Vitest87·타입·린트·빌드가 통과했다. 두 API를 함께 포함한 실제 브라우저21개와 모의15개도 재실행에서 통과했다. 실제 예약 전용룸의 최종ACTIVE2건/서로 다른 회원2명·중복 추가 저장 없음까지 확인했다. 첫7성공14실패를 없던 일로 처리하지 않고 원시 로그·화면·DB 연결 단절 증거와 재실행 설정을 보존했다.

테스트 파일은 `6ac82d84ee8a610e79da5d49cd71a512d0bea1e3`에 포함한다. 관련 서버/실제 브라우저 실행 시점의 HEAD는12395ab와 신규 테스트가 있던 작업폴더이고, 모의 브라우저는6ac82d8이다. 이 사이 제품과 테스트 내용은 동일하며 후속 문서 결과 추가로 제품·테스트를 바꾸지 않는다. 환경은 Linux ARM64/Java21/Node24/PostgreSQL17.12/Playwright1.65.2·Chromium159다.

실행은 `python3 backend/scripts/verify_auth_e2e.py`, frontend의 `npm run test:browser -- --workers=1`를 순차로 사용했다. 마지막 재검증만 검증 전용 PATH의 동일 Java21에 `-XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Xmx384m`, Go 프로세스에 `GOMAXPROCS=1`을 적용했다. 테스트 시간제한·단언·브라우저 기능·제품/CI 실행 설정은 바꾸지 않았다. 전체 인자·SHA·시각·실패/성공 로그는 로컬 `.cache/studyroom-a07-a10-integration-20261225-evidence`에 보관한다.

같은 시각 중단된 기존 개인 미리보기 DB는 해당 컨테이너·본인 PID/UID·원래 JAR를 확인한 뒤 연결을 복구했다. 소스와 프론트 PID·회원 전체 행은 보존하고 비밀번호 초기화는 하지 않았다. 호스트 서비스나 다른 서버는 변경하지 않았으며 환경 중단의 근본 원인 해결을 주장하지 않는다.

검토용 새 통합 PR의 동일 최종 HEAD 필수CI5개에서 일반 설정 서버 전체/프론트/실제 브라우저 실행을 확인한다. 원본 PR21/34·공통 시안 PR33의 사람 검토·승인, 운영 제한 정책 확대와 최종 운영 수용은 별도다. 이 통합 초안이나 검증 결과를 자기 승인·실제 dev 병합·운영 배포로 기록하지 않는다.

### 독립 검토

requesting-code-review 절차의 새 읽기 전용 검토1회에서 Critical0/Important0/Minor0이었다. 신규 테스트와 공통 메뉴/모바일/협업 충돌 해결, 두 writer·실행 XML/로그·변형 실패/복구를 대조했다. 검토 소스는6ac82d8이며 이후 변경은 이 문서의 실행 결과와 검토 기록뿐이다. 새 코드나 테스트를 추가 수정하지 않았다.
미검증으로 구분한 항목은 다른 CC 전체·운영자 자율 정책 확대·A09 최종 UI 취합·학교SSO/Windows 실기기·운영 배포/복구·사람 승인이다. 범위 구분을 수용하며 이번 통합 검증으로 이 항목들을 완료 처리하지 않는다. 동일 새 HEAD의 필수CI는 새 통합 PR 검사 탭과 이슈20 최신 결과에서 별도로 확인한다.


### 게시 전 A10 갱신과 최신 소스의 재검증

게시 전 원격 보호 확인이 A10 새 커밋 `ab28dc940add50c77ffb408a132846e305bc59ef`를 감지했다. 이전 버전의 원격 push/초안 PR 생성은 진행하지 않고 정책 변경을 원본 merge `9a8890dd64927bfd1066dbe847d6056e4fbcd90c`로 반영했다. 협업·D14/D15의 충돌2곳에서 양쪽 이력을 보존했다.
앞선157/87/21/15와6ac82d8 독립 검토는 이전 A10 `26c7c970` 기준이다. 해당 원시 증거를 `before-policy-update/`에 보존하고 새 소스의 통과로 소급하지 않는다.
새 CC04 제한 구간은10:05~10:06이며 일반 예약은10:00~11:00이다. D15의1분·장기 제한·초/소수초 거절·가용성 및 일반 예약의 기존 시간 정책을 함께 재검증한다. 서버/UI/API/관련 원본 테스트는 ab28dc9와 동일하고 통합 측 변경은 CC04 구간과 최신 상태 문서다.
focused6개는 UTC 2026-12-25T05:54:23.671678+00:00 ~ 2026-12-25T05:54:53.372185+00:00에 실패/오류/skip0·exit0으로 통과했다. 당시 소스는9a8890d와 갱신한 테스트 작업폴더다. 후속 잠금 제거 변형·관련 회귀·화면·독립 재검토·최종 CI 결과는 아래 최신 실행 결과에 구분한다.

최신1분 테스트의 룸 잠금 제거 변형도 UTC 2026-12-25T05:55:51.081666+00:00 ~ 2026-12-25T05:56:32.936114+00:00에3회 모두 같은 실제 PG 잠금 대기 assertion에서 실패했다(Gradle exit1, 오류/skip0). 원본 SHA256 `e47490683ff05d4be98e2d72383bc62e8c01033c927663871a7390b3baa02cac`로 복구했다. 이전 정책 변형과 최신 변형의 로그를 각각 보존한다.

### D15 최신 소스의 로컬 실행 결과

| 검사 | 실제 결과 | UTC 구간 |
|---|---|---|
| create | 103개 PASS·실패/오류/skip0 | 2026-12-25T05:56:33.022672+00:00 ~ 2026-12-25T05:57:44.024689+00:00 |
| surrounding | 57개 PASS·실패/오류/skip0 | 2026-12-25T05:57:44.026563+00:00 ~ 2026-12-25T05:58:41.324536+00:00 |
| npm-ci | PASS | 2026-12-25T05:58:41.416222+00:00 ~ 2026-12-25T05:58:44.045946+00:00 |
| frontend-test | PASS | 2026-12-25T05:58:44.046246+00:00 ~ 2026-12-25T05:59:06.621184+00:00 |
| typecheck | PASS | 2026-12-25T05:59:06.621664+00:00 ~ 2026-12-25T05:59:10.802705+00:00 |
| lint | PASS | 2026-12-25T05:59:10.803060+00:00 ~ 2026-12-25T05:59:13.898614+00:00 |
| build | PASS | 2026-12-25T05:59:13.898959+00:00 ~ 2026-12-25T05:59:18.495887+00:00 |
| mock | 15개 PASS | 2026-12-25T06:02:55.616886+00:00 ~ 2026-12-25T06:03:09.662981+00:00 |

관련 서버103+57=160개·bootJar, fresh npm ci·Node4+Vitest87·타입/린트/빌드, 별도 모의 Playwright15개가 통과했다. 새 A10 단위/DB/API 경계에는1분·30일 초과·초/소수초·현재/역전 거절과 부분 슬롯 차단/해제 복원이 포함된다. 신규 CC04의1분 구간6회와 잠금 제거 변형3회 기대 실패는 별도 영수증으로 보존한다.

최신 실제 브라우저는21개 중12성공9실패/exit1이었다. 첫 별도 관리 JVM이 JNI/native thread 생성 실패로 종료했고 여러 docker exec와 이후 요청도 실패했다. 로그·캡처·서버 기록은 `latest-browser-blocked/`에 보존했다. 이를 최신 제품의 전체 통과로 기록하지 않으며 이전26c7c970 정책의21개 통과 결과로 대체하지 않는다. 로컬 추가 재시도 대신 동일 최종 커밋의 GitHub CI 일반 설정에서 서버 전체·실제 브라우저21개를 끝까지 실행해 결과를 확인한다.

현재 제품/테스트 검토 소스는 `f49559eb42860077c8021fe556ec8bd93addbc1d`다. 그 전 최신 focused/related 실행은9a8890d와 변경된 테스트 작업폴더, 이후 프론트/브라우저 실행은 영수증의 SHA를 따른다. 이 문서의 최종 결과 추가로 제품·테스트를 바꾸지 않는다. 원본 PR21/34의 사람 승인·실제 병합과 운영 수용은 별도다.

최신 소스 f49559e의 읽기 전용 후속 검토에서도 Critical0/Important0/Minor0이었다. 정책 원본의 서버/UI/API/테스트 일치와 최신 focused6·변형3·관련160·프론트87·모의15·문서 결과를 대조했고, 실제 화면12성공9실패는 BLOCKED·원격CI 대기로 구분했다. 이전 정책확대 WATCH는 D15 반영으로 해소됐으며 사람 승인·최종 병합/운영 수용은 별도다. 후속 변경은 이 실행 결과 문서뿐이고 제품/테스트는 f49559e와 동일하다.

## PR33 보완의 PR21 전파 검증 — 2026-12-25

기준 부모 `5479848586f0781cb24c11e9de8c87503490059b`와 전파 코드 `af952b029fda84f5c07551454892218fee22ad3b`를 구분한다. PR33 `e07a2c1`의 원본 이력 및 그 이후의 선행 개인 PR 보완을 순차 merge했다. 기존 예약 시안에 있던 전체 예약 가능 기간의 시작·끝 연월은 유지하면서 유효한 선택 날짜의 연월 제목을 함께 표시한다. 날짜 버튼·직접 입력·다음/이전 날·빈 날짜 회귀와320/390/1440px 모의 화면에서 선택 제목 및 전체 기간을 확인한다. PR21 통합 중 기간만 유지했을 때 경계3개가 실패함을 먼저 확인했으며 원시 RED 로그를 보존한다.

| 명령 | 실제 결과 |
|---|---|
| `npm ci` | fresh install exit0 |
| `npm test -- --maxWorkers=1` | Node4 + Vitest85 PASS |
| `npm run typecheck`, `npm run lint`, `npm run build` | 모두 exit0 |
| `npm run test:browser -- --workers=1` | 모의 Playwright15개 PASS |
| `python3 scripts/validate_docs.py` | exit0, 이 기록 추가 후 재검증 |
| `python3 -m unittest discover -s scripts/tests -v` | PR 경로7개 PASS |

프론트 명령은 `frontend/`, 그 외는 루트다. 실행 구간 `2026-12-25T19:37:48.456843+00:00` ~ `2026-12-25T19:38:40.310767+00:00`. Linux ARM64 Jupyter/CPU affinity2/브라우저 worker1로 순차 실행했다. 명령 배열·SHA·UTC·종료 코드·원시 로그는 로컬 `studyroom-pr33-propagation-20261225-evidence/pr21`에 보존한다. 로컬 실제 서버 브라우저와 서버 전체 suite는 기존 native thread/PID·Docker 자원 장애 이력 및 서버 코드 변경 없음에 따라 **NOT RUN**이다. 최종 동일 HEAD CI5에서 서버 전체/JAR·Compose·실제 Playwright17·모의15·Vitest85의 실제 단계와 로그를 별도로 확인한다. 과거 성공 기록을 이번 커밋 성공으로 소급하지 않는다. 최종 결과는 PR21 검사 탭과 이슈20에 기록한다.

backend·API·스키마·의존성/lock·일반 예약 정책·라우터·인증 세션·실제 E2E 실행기/모바일 목록은 이 PR의 전파 전 부모와 같다. 기존 USER/ADMIN 예약·운영 제한 등 해당 기능의 실행 검사도 유지한다. 실행 중인 기존 미리보기 소스/JAR·계정과 사용자 초안을 보존하며 각 PR의 Draft/사람 검토 대기를 유지한다. 사람 승인·실제 dev 병합·전체 운영 수용·배포는 별도다.


## PR33 보완의 PR35 전파 검증 — 2026-12-25

기준 부모 `2bb49b429df0c3d0d900912004b23585f72d2622`와 전파 코드 `0471cc75eaa5105db95d66b246c44fd8f0aeaab2`를 구분한다. PR33 `e07a2c1`의 원본 이력 및 그 이후의 선행 개인 PR 보완을 순차 merge했다. 기존 예약 시안에 있던 전체 예약 가능 기간의 시작·끝 연월은 유지하면서 유효한 선택 날짜의 연월 제목을 함께 표시한다. 날짜 버튼·직접 입력·다음/이전 날·빈 날짜 회귀와320/390/1440px 모의 화면에서 선택 제목 및 전체 기간을 확인한다. PR21 통합 중 기간만 유지했을 때 경계3개가 실패함을 먼저 확인했으며 원시 RED 로그를 보존한다.

| 명령 | 실제 결과 |
|---|---|
| `npm ci` | fresh install exit0 |
| `npm test -- --maxWorkers=1` | Node4 + Vitest91 PASS |
| `npm run typecheck`, `npm run lint`, `npm run build` | 모두 exit0 |
| `npm run test:browser -- --workers=1` | 모의 Playwright15개 PASS |
| `python3 scripts/validate_docs.py` | exit0, 이 기록 추가 후 재검증 |
| `python3 -m unittest discover -s scripts/tests -v` | PR 경로7개 PASS |

프론트 명령은 `frontend/`, 그 외는 루트다. 실행 구간 `2026-12-25T19:39:40.949444+00:00` ~ `2026-12-25T19:40:35.250605+00:00`. Linux ARM64 Jupyter/CPU affinity2/브라우저 worker1로 순차 실행했다. 명령 배열·SHA·UTC·종료 코드·원시 로그는 로컬 `studyroom-pr33-propagation-20261225-evidence/pr35`에 보존한다. 로컬 실제 서버 브라우저와 서버 전체 suite는 기존 native thread/PID·Docker 자원 장애 이력 및 서버 코드 변경 없음에 따라 **NOT RUN**이다. 최종 동일 HEAD CI5에서 서버 전체/JAR·Compose·실제 Playwright21·모의15·Vitest91의 실제 단계와 로그를 별도로 확인한다. 과거 성공 기록을 이번 커밋 성공으로 소급하지 않는다. 최종 결과는 PR35 검사 탭과 이슈20에 기록한다.

backend·API·스키마·의존성/lock·일반 예약 정책·라우터·인증 세션·실제 E2E 실행기/모바일 목록은 이 PR의 전파 전 부모와 같다. 기존 USER/ADMIN 예약·운영 제한 등 해당 기능의 실행 검사도 유지한다. 실행 중인 기존 미리보기 소스/JAR·계정과 사용자 초안을 보존하며 각 PR의 Draft/사람 검토 대기를 유지한다. 사람 승인·실제 dev 병합·전체 운영 수용·배포는 별도다.


## CC07·CC12 취소·생성 실제 HTTP 회귀 — 2026-12-26

실행자 송원진. 기준 커밋 `86bb5b4cf94a1a49de7e9320cb105b1ac3b5b49d`에 새 테스트·문서를 추가한 작업트리에서 실행했다. 새 `ReservationCancellationRaceHttpTest.java`의 SHA-256은 `208a5b92c9edb70c8336f4327344951a30ad683f08ce00a658c2600897e6f3c9`다. 제품 소스는 기준 커밋과 같다. 최종 커밋의 기본 설정 전체 검증은 CI에서 별도로 확인하며 아래 로컬 결과와 구분한다.

| 검증 | 실제 결과 | UTC 실행 구간 |
|---|---|---|
| 최초 새 테스트 | FAIL12: JDBC Map의 Timestamp를 OffsetDateTime으로 직접 변환한 테스트 오류 | 07:46:57~07:47:30, 원시 실패 XML/로그 보존 |
| 시간 조회를 명시적 OffsetDateTime 매핑으로 수정 후 새4경합×3회 | PASS12, 실패/오류/생략0, 테스트18.684초 | 07:47:54~07:48:26 |
| 취소 경로의 룸 잠금을 생략한 로컬 변형 | 기대 FAIL3: 취소를 기다리는 제품 룸 SELECT 잠금이 관찰되지 않음 | 07:48:43~07:49:26 |
| 회원 중복 검사에서 ACTIVE 조건을 제거한 로컬 변형 | 기대 FAIL3: 취소 커밋 뒤에도 생성201 대신409 MEMBER_RESERVATION_CONFLICT | 07:49:26~07:49:51 |
| 원본 복구 후 예약·취소·운영 제한·룸 잠금 관련11클래스 | PASS155, 실패/오류/생략0, 빌드1분48초. 새12회 포함 | 07:49:59~07:51:48 |

첫 실패는 제품 결함 또는 변형 검증의 RED로 세지 않는다. 변형2종은 의도한 assertion 실패를 각각 XML에서 확인했으며 컴파일/인프라 오류를 기대 실패로 세지 않았다. 두 제품 파일을 원본 바이트로 복구한 뒤 `git diff --exit-code -- backend/src/main`과 실제 회귀를 확인했다. 기존 테스트·검증 이력은 유지한다.

Linux ARM64 Jupyter, Temurin Java21.0.13.1, Gradle Wrapper9.9.3, 격리된 digest 고정 PostgreSQL Testcontainers를 사용했다. Java/브라우저는 순차 실행하고 CPU affinity2/Gradle worker1/Spring context cache1/SerialGC를 적용했다. Gradle heap256MiB·Metaspace192MiB는 로컬 자원 제한용이며 기본 설정의 전체 CI 성공을 대신하지 않는다. 기존 서버를 중지하지 않았다.

```sh
# 저장소 backend/에서 실행. affinity의 0,1은 이 환경의 허용 CPU다.
export JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Dspring.test.context.cache.maxSize=1'
export GOMAXPROCS=1
taskset -c 0,1 ./gradlew test \
  --tests '*ReservationCancellationRaceHttpTest' \
  --rerun-tasks --no-daemon --console plain --max-workers=1 \
  '-Dorg.gradle.jvmargs=-Xmx256m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2'
# 원본 복구 후 관련 회귀: 위 --tests를 아래 세 패턴으로 대체
# --tests 'com.studyroom.reservation.*' --tests 'com.studyroom.closure.*' --tests 'com.studyroom.room.locking.*'
```

변형 실행은 각각 `--tests '*ReservationCancellationRaceHttpTest.sameRoomCreationWaitsForCancellationCommit'`, `--tests '*ReservationCancellationRaceHttpTest.sameMemberOtherRoomRechecksAfterCancellationCommits'`로 범위를 한정했다. 네 경합의 응답·DB 수용 조건과 잠금 관찰 방법은 [테스트 계획](../test-plan.md)의 같은 날짜 절을 따른다. 전체155는 순수 정책 단위 검사도 포함하며 전부 실제 HTTP 검사라는 뜻은 아니다.

명령 배열/실제 종료 코드·UTC·JUnit XML·새 테스트 및 원본 복구 SHA-256은 로컬 `studyroom-cancel-create-http-20261226-evidence`에 보존한다. Gradle의 향후10버전 비호환 사용 경고와 Mockito의 CDS 안내는 원시 로그에 남았으며 경고를 제거했다고 주장하지 않는다.

이번 로컬 서버 전체 suite·실제 서버 Playwright·프론트 재실행은 **NOT RUN**이다. 서비스/화면은 그대로이며 로컬 native thread/PID·Docker 문제 이력에 따라 새 테스트/관련 회귀에 한정했다. 최종 같은 HEAD의 CI5에서 기본 설정 전체 서버/JAR·Compose·Vitest91·모의 Playwright15·실제 PostgreSQL/JAR Playwright21의 주요 단계와 로그를 확인한다. 실제 최종 성공 여부는 PR35 검사 탭과 [이슈20](https://github.com/goyoomin/study-room-reservation-system/issues/20) 최신 기록을 따른다.

PR35 초안/사람 검토 대기를 유지한다. 이번에 다른 PR로 전파하거나 운영 수용/학교SSO·실기기·HTTPS/배포를 검증하지 않는다. 기존 미리보기 소스/JAR·계정과 사용자 파일을 보존한다. 자동 검증·독립 코드 검토는 고유민의 사람 승인이나 실제 dev 병합을 대신하지 않는다.
