# A09 운영자 예약 현황 시안 적용 검증

송원진 / 기준일 2026-12-23 UTC / PR23 초안. 실제 최종 검증과 원격 CI 결과를 확인하여 아래 기록을 갱신한다.

## 범위

시안12·13 PC/모바일의 운영 메뉴·필터·열 정렬 목록·카드·상세 패널을 적용한다. API에 있는 예약자·문자열ID·서울 시간·신청 인원·상태·생성/취소 시각만 표시한다. 원본 PR21·PR33과 실제 dev의 A06·A08을 통합한다. 시안 구현 기준 `57078e1` 이후에는 서버 제품/API/Flyway/의존성·lock을 변경하지 않는다. PR23 전체에는 기존 A09와 선행 A07 구현이 함께 포함된다. 담당·공통 파일 영향은 [협업 기록](../collaboration.md)에 구분한다.

## 실제 실패와 보완

- 초기 공통 인증 메뉴 충돌 정리의 괄호 누락으로 SSR 검사가 실패했다. 원본 함수와 A09 링크를 복원하고 기준선 전체 회귀를 통과한 뒤 merge했다. 협업 문서는 원시 충돌의 양쪽 모든 비어 있지 않은 행이 보존되는지 대조했다.
- 새 내 예약 세션 재확인 경로가 화면 밖 A09 개인정보 캐시 정리를 건너뛰었다. 캐시 잔존 회귀를 실패시킨 뒤 두 훅의 취소·정리 절차를 통합했다. 기존 취소된 옛 인증 응답 보호도 유지한다.
- 실제 브라우저에서 상세의 Tab 끝 초점이 문서로 이동하는 것을 확인했다. 두 닫기 버튼을 순환하도록 보완하고320·375·1440px에서 Tab/ESC·복귀·바깥 영역 닫기·내부 클릭 보존을 재검증했다.
- 마지막 독립 검토1회: Critical0/Important2/Minor0. 생성 후 A08 목록키 누락과 취소 후 A09 목록키 불일치는30초 캐시 행동 회귀2개를 RED→GREEN으로 수정했다. 실제 생성→내 예약→취소→운영 현황 복귀 검사도 추가했다.
- 첫 실제17 E2E는13성공/4실패였다. 새 검색 응답 대기 코드의 select 라벨 exact 조회와 A06 검사의 옛 가용성 제목이 각각 PC·모바일에서 실패했다. 현재 combobox 이름과 실제 화면 제목으로 보완하고 기존 API·DB·검색/페이지·룸 상태 단언을 유지했다.
- jsdom의 dialog 메서드 부재, fixture 정리 순서, React Query 비동기 통지 대기, RTL에서 지원하지 않는 exact 옵션과 잘못된 실행 디렉터리의 도구 오류는 최종 성공과 구분해 보관한다. 미실행·실패를 성공으로 소급하지 않는다.

- 최종 미리보기 시각 검사에서 검색 버튼 hover에 공통 스타일이 덮여 글자 대비1.05:1이 되는 것을 재현했다.320·375·1440px에서 대비4.5:1 이상 검사를 먼저 실패시킨 뒤 전용 hover 스타일로 보완했다.

## 실행 결과

환경: Linux ARM64, Java21, Node24.22.2, npm11.19.1, PostgreSQL17.12, Playwright1.65.2/Chromium, Jupyter 하위 경로. 검증기는 CPU2·Gradle worker1·Spring context cache1을 해당 검사 프로세스에만 적용했다. 기존 실행 서버를 중지하여 자원을 확보하지 않았다.

| 실제 명령 | 소스·범위 | 결과 |
|---|---|---|
| `npm ci` | `687c002` | 성공 |
| `npm test` | 같은 소스, Node4 + Vitest117 | 성공 |
| `npm run typecheck`, `npm run lint`, `npm run build` | 같은 소스 | 모두 성공 |
| `./backend/gradlew -p backend test --tests 'com.studyroom.room.admin.*' --tests 'com.studyroom.reservation.mine.*' --tests 'com.studyroom.reservation.cancel.*' --tests 'com.studyroom.admin.reservations.*' bootJar --rerun-tasks --no-daemon --console plain --max-workers=1` | `c724602`, 실제 PG 기능78개, 실패·오류·skip0 | exit0, 1분3초 |
| `python3 backend/scripts/verify_auth_e2e.py` | `687c002`, 실제 PG·JAR·Vite·Chromium19개 | exit0, 1.8분 |
| `npm run test:browser -- --workers=1` | 같은 소스, 모의20개 | exit0, 20.1초 |
| `python3 scripts/validate_docs.py` | 현재 작업 문서 | exit0 |
| `python3 -m unittest discover -s scripts/tests -v` | 기존 PR 경로7개 | exit0 |

명령의 프론트 실행 위치는 `frontend/`, 그 외는 저장소 루트다. Gradle JVM은 `-Xmx256m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2`, 공통 Java 환경은 `-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1`이었다. PostgreSQL78 검사는 서버 전체 suite 재실행이 아니다. 그 실행 이후 최종 소스까지 `backend/` 전체 diff가 비어 있음을 대조했고 최종 CI에서는 일반 서버 전체 검사를 별도로 확인한다.

실제19 E2E에는 기존 인증·공개 룸·가용성·생성·A06·A08·A09의 PC/모바일과 새 생성→내 예약→취소→운영 현황 재진입2개가 포함된다. 마지막 예약 검증 전용룸은 ACTIVE2건·서로 다른 회원2명이고 중복 신청 추가 저장은 없었다. 새 통합 재진입 검사는 실제 POST201과 본인 취소, 같은 QueryClient의 목록 갱신을 확인한다.

모의20개에는320/375/1440px 목록·native 상세 모달·Tab/ESC·초점 복구·바깥/내부 클릭, 최대길이·401 개인정보 제거,641/768/960px ADMIN 헤더, 기존 공개/인증/예약 시안과 룸 관리 회귀가 포함된다. 가상 응답에 대한 화면 검사를 실제 서버 검사로 표현하지 않는다.

전체 실행 시각·SHA·원본 명령 배열·종료 코드는 로컬 `final-post-review/receipts.json`과 최초 PostgreSQL `first-integrated-run-failed/receipts.json`에 보관했다. 기능 코드 검증 소스는 `687c002d`이고 이후 문서 변경은 별도 커밋이다. 원래 실패 결과를 보존했으며 최종 문서 커밋의 원격 CI 결과는 PR23 검사 탭과 이슈22의 실행 기록에서 확인한다.

## 남은 범위

예약·취소·룸 변경·운영 제한의 전체 실제 HTTP 경합, 운영HTTPS·학교SSO·Windows 실기기·배포는 이번 검증 범위 밖이다. 비밀번호8자·최소인원·연장·웹푸시와 API 없는 시안 기능은 후속 작업이다. 원본PR21/33 선행 검토와PR23 사람 승인을 대신 완료로 기록하지 않는다.

로컬 최종 실행 시각: 2026-12-23T01:48:27.302014+00:00 ~ 2026-12-23T01:51:33.323144+00:00.기능 검증 전체 SHA: `687c002d562862a1b3e299095f3c71d4d5c15248`.

추가 hover 보완 후 `npm test` Node4+Vitest117·타입·린트·빌드와 모의20개(13.6초)를 다시 통과했다. 이 추가 실행은 `abc6b1f` 이후 hover CSS·대비 회귀·본 문서 변경 상태에서 실행했으며 시각은 2026-12-23T01:57:26.978598+00:00 ~ 2026-12-23T01:57:55.827789+00:00이다. 실제19개 기능 실행 소스687c002와 비교한 이후 제품 차이는 검색 hover CSS뿐이고, 최종 커밋의 실제19개 실행은 원격 CI에서 별도로 확인한다.


## 2026-12-25 최신 A07·A10 통합 회귀

기준 부모는 dev `f1f3077c7f210baff463cce8a7842a17565547b9`, 기존 A09 `e9ae5f94a51b00c3bb25c4aea336d6810913809a`, PR35 `2bb49b429df0c3d0d900912004b23585f72d2622`다. 통합 커밋 `cf303ddeac797c6192fdf2622f9af61077591be1` 이후 테스트 변경 상태에서 아래 명령을 실행했다. 최종 커밋 CI는 PR23 검사 탭과 이슈22에서 별도로 확인한다.

기존 A09 ADMIN 헤더에 운영 제한 진입이 없음을 단위 회귀2개의 실패로 확인하고 링크를 통합했다. 첫 프론트 통합 실행은 Vitest125개 통과 후 타입 검사에서 RTL에 없는 `exact` 옵션으로 실패했다. 해당 테스트 옵션을 제거하고 아래 전체 검사를 재실행했다. 원래 실패 로그를 보존한다.

| 명령 | 실제 결과 |
|---|---|
| `npm ci` | 통합 최초 실행 exit0 |
| `npm test -- --maxWorkers=1` | Node4 + Vitest125 PASS |
| `npm run typecheck`, `npm run lint`, `npm run build` | 모두 exit0 |
| `./backend/gradlew -p backend test --tests com.studyroom.admin.reservations.AdminReservationApiTest --tests 'com.studyroom.closure.*' --tests com.studyroom.reservation.create.ReservationClosureRaceHttpTest bootJar --rerun-tasks --no-daemon --console plain --max-workers=1` | 실제 PostgreSQL59개, 실패·오류·skip0, exit0 |
| `npm run test:browser -- --workers=1` | 모의 API Playwright20개 PASS |
| `python3 scripts/validate_docs.py` | exit0, 문서 추가 후 다시 검증 |
| `python3 -m unittest discover -s scripts/tests -v` | 기존 PR 경로7개 PASS |

실행 구간 `2026-12-25T17:59:10.542032+00:00` ~ `2026-12-25T18:01:11.163038+00:00`. 프론트 명령은 `frontend/`, 그 외는 저장소 루트다. Jupyter Linux ARM64, CPU affinity2·브라우저 worker1·Spring test context cache1로 순차 실행했다. Gradle JVM `-Xmx256m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2`를 적용했다.59개는 A09·A10·CC04의 선택 검사이며 서버 전체 검사를 대신하지 않는다. 실행 명령 배열·UTC·SHA·실패는 로컬 `studyroom-a09-a10-sync-20261225-evidence`의 단계별 `receipts.json`/로그에 보존한다.

실제 서버 Playwright는 로컬 **NOT RUN**이다. 이전 단계의 native thread/PID 고갈·Docker 중단을 재현하지 않도록 기존 미리보기는 보존하고 최종 동일 HEAD의 원격 CI에서 실제 전체 실행을 확인한다. 이번 실제 전체 예상은25개(PC·모바일의 기존 USER/ADMIN 예약 이동을 둘 다 유지), 모의20개다. 새 실제 검사는 같은 SPA에서 기존 가용 시간 선조회→운영 현황→1분 제한 등록→슬롯 차단/인접 허용→해제→슬롯 복원을 확인한다. 아직 실행하지 않은 실제 검사를 성공으로 기록하지 않는다.

기존 이력의 API/서버/정책 불변 표기는 당시 시안 적용 범위다. 이번에는 PR35의 A07·A10 원본 서버/정책 이력도 포함하며 통합 자체에서 스키마·의존성·일반 예약 정책은 변경하지 않는다. 사람 승인·선행 PR 병합·운영 수용·배포는 별도다.


## PR33 보완의 PR23 전파 검증 — 2026-12-25

기준 부모 `90cfa2178bfad96c981ab7a5a7933a939c8423ec`와 전파 코드 `e3dd840984d65fc2d0e0a89c901fa821a28d996c`를 구분한다. PR33 `e07a2c1`의 원본 이력 및 그 이후의 선행 개인 PR 보완을 순차 merge했다. 기존 예약 시안에 있던 전체 예약 가능 기간의 시작·끝 연월은 유지하면서 유효한 선택 날짜의 연월 제목을 함께 표시한다. 날짜 버튼·직접 입력·다음/이전 날·빈 날짜 회귀와320/390/1440px 모의 화면에서 선택 제목 및 전체 기간을 확인한다. PR21 통합 중 기간만 유지했을 때 경계3개가 실패함을 먼저 확인했으며 원시 RED 로그를 보존한다.

| 명령 | 실제 결과 |
|---|---|
| `npm ci` | fresh install exit0 |
| `npm test -- --maxWorkers=1` | Node4 + Vitest129 PASS |
| `npm run typecheck`, `npm run lint`, `npm run build` | 모두 exit0 |
| `npm run test:browser -- --workers=1` | 모의 Playwright20개 PASS |
| `python3 scripts/validate_docs.py` | exit0, 이 기록 추가 후 재검증 |
| `python3 -m unittest discover -s scripts/tests -v` | PR 경로7개 PASS |

프론트 명령은 `frontend/`, 그 외는 루트다. 실행 구간 `2026-12-25T19:40:37.732722+00:00` ~ `2026-12-25T19:41:39.737367+00:00`. Linux ARM64 Jupyter/CPU affinity2/브라우저 worker1로 순차 실행했다. 명령 배열·SHA·UTC·종료 코드·원시 로그는 로컬 `studyroom-pr33-propagation-20261225-evidence/pr23`에 보존한다. 로컬 실제 서버 브라우저와 서버 전체 suite는 기존 native thread/PID·Docker 자원 장애 이력 및 서버 코드 변경 없음에 따라 **NOT RUN**이다. 최종 동일 HEAD CI5에서 서버 전체/JAR·Compose·실제 Playwright25·모의20·Vitest129의 실제 단계와 로그를 별도로 확인한다. 과거 성공 기록을 이번 커밋 성공으로 소급하지 않는다. 최종 결과는 PR23 검사 탭과 이슈22에 기록한다.

backend·API·스키마·의존성/lock·일반 예약 정책·라우터·인증 세션·실제 E2E 실행기/모바일 목록은 이 PR의 전파 전 부모와 같다. 기존 USER/ADMIN 예약·운영 제한 등 해당 기능의 실행 검사도 유지한다. 실행 중인 기존 미리보기 소스/JAR·계정과 사용자 초안을 보존하며 각 PR의 Draft/사람 검토 대기를 유지한다. 사람 승인·실제 dev 병합·전체 운영 수용·배포는 별도다.


## 2026-12-26 PR23 신규 P1/P2 리뷰 보완

고유민 리뷰6512813129, 기준 부모 `43bd9dda592fd7474a64547674c1657d8021e5f5`. P1은 신선한 ADMIN/예약 캐시로 진입할 때 서버 확인 전에 이전 예약자 표시, P2는 화면 밖 세션 변경 시 운영 제한 캐시 정리 누락이다. 서버 인증 우회나 새 개인정보의 무단 서버 조회를 확인했다는 의미는 아니다. 제품/테스트 커밋은 `9c01612855ee80552eb0864357e4cff51ff18490`이며 아래 마지막 실행 작업트리의6개 프론트 파일과 해당 커밋 파일의 SHA256이 일치함을 대조했다. 영수증 HEAD43bd는 실행 당시 바닥 커밋이며 미커밋 수정 상태를 숨기지 않는다.

### 실패와 단계별 보완

1. 최초 새 단위14개 중12실패/2통과. 진입/탭 복귀 전 예약자·상세·검색 노출과 제한 캐시/요청 잔류를 실제 QueryClient·API 경계에서 재현했다.
2. P1 가드 적용 후3실패/11통과로 P2 세 경우만 남았다. 개인 정리 접두사에 `admin-closures`를 추가한 뒤14개 모두 통과했다. 기존 운영자 테스트의 세션 fixture는 전달된 member를 실제 `auth/me` 응답으로도 설정해 새 확인 호출과 일치시켰으며 기존 권한/오류/캐시 단언을 제거하지 않았다.
3. 추가 회귀에서 오래된 목록이 focus 재확인보다 먼저 재요청되는1실패를 확인했다. 목록의 독립 focus/reconnect 재조회를 끄고 세션 확인 후 mount 시 조회하도록 했다.
4. 동일 계정의 적용 조건 소실과 offline paused에서 확인 전 캐시 표시2실패를 확인했다. 개인정보 없는 검색 조건 상태만 계정 키로 보존하고 개인 조회·상세는 확인 중에 닫으며 paused도 확인 중으로 취급했다. 최종 새 단위16개 모두 통과했다.
5. 첫 모의 브라우저는21통과/1실패였다. 테스트가 문서에 전달한 non-bubbling 복귀 이벤트가 window 구독기에 도달하지 않아 요청 대기가 시간 초과했다. 실제 설치된 query-core의 window 이벤트 구독을 확인하고 모의/실제 Playwright 모두 window로 명시 전달하도록 수정했다. 원래 실패 로그·오류 context는 `first-mock-failed`에 보존했다. 최종 모의22개가 통과했다.

### 마지막 로컬 결과

| 명령 | 실제 결과 |
|---|---|
| 기준 fresh `npm ci`, 기준 `npm test -- --maxWorkers=1` | exit0, Node4/Vitest129 PASS |
| `npm exec -- vitest run src/features/admin/reservations/session-privacy.test.tsx --maxWorkers=1` | 최종16개 PASS, 실패·skip0 |
| `npm test -- --maxWorkers=1` | Node4/Vitest145 PASS |
| `npm run typecheck`, `npm run lint`, `npm run build` | 모두 exit0 |
| `npm run test:browser -- --workers=1` | 모의 Playwright22개 PASS,20.0초 |
| `python3 scripts/validate_docs.py` | exit0, 문서 추가 후 재검증 |
| `python3 -m unittest discover -s scripts/tests -v` | PR 경로7개 PASS |

프론트 명령은 `frontend/`, 그 외는 루트다. 마지막 실행 구간 `2026-12-26T06:46:30.774097+00:00` ~ `2026-12-26T06:47:34.356236+00:00`. Linux ARM64 Jupyter, CPU affinity2/브라우저 worker1로 순차 실행했다. 원래 RED·중간 성공·추가 실패·마지막 성공은 로컬 `studyroom-pr23-session-review-20261226-evidence`의 단계별 영수증/명령 배열/UTC/로그와 파일 SHA에 보존한다. 선택 실행의 skipped14개는 의도한 실패 재현 범위이며 마지막 전체 성공과 구분한다.

실제 서버 브라우저와 서버 전체 suite는 로컬 **NOT RUN**이다. 기존 native thread/PID·Docker 자원 장애 이력을 반복하지 않고 최종 동일 HEAD CI5의 전체 서버/JAR·Compose·실제27/모의22/Vitest145 실행을 필수로 확인한다. 실제27개는 기존25개를 보존하고 PC·모바일의 다른 탭 로그아웃2개를 추가한 발견 수이며, 아직 실행하지 않은 검사를 성공으로 기록하지 않는다. 최종 실제 결과는 PR23 검사 탭·이슈22·해당 리뷰 답신을 따른다.

헤드리스 Chromium의 두 페이지가 모두 visible임을 실측했다. 따라서 복귀 이벤트는 window에 명시 전달한다. 실제 E2E는 공유 쿠키·정상 CSRF 로그아웃·서버401·개인정보 제거를 사용하지만 물리 Windows 탭 전환/학교 SSO·운영 HTTPS 수동 검증은 아니다. backend/API·스키마·의존성/lock·예약 정책·라우터/CI는 변경하지 않았다. 기존 미리보기 소스/JAR/계정과 다른 PR은 보존하며 Draft·사람 재검토/승인·실제 dev 병합은 별도다.


## 최신 dev·취소/생성 경합 통합의 A09 보존 검증 — 2026-12-26

기준 `481a09765305c6acf1861a9d9a77a1e6dafbfceb`에 PR35 `25c75270614cbca1609e8ee417223fb681aed1f2`를 원본 merge한다. incoming은 dev `bdbc49e`와 `ReservationCancellationRaceHttpTest`의 실제 취소/생성4경합×3회를 포함한다. 새317줄 테스트의 SHA-256 `208a5b92c9edb70c8336f4327344951a30ad683f08ce00a658c2600897e6f3c9`가 PR35 blob과 같다. 원본의 과거 변형/실행 기록은 이력으로 유지하며 이번 실행으로 소급하지 않는다.

협업 문서·테스트 계획2충돌에서 양 부모의 모든 비공백 행 누락0을 확인했다. 전체 프론트 파일은 기준481과 바이트가 같으며, 운영자 세션 확인 전 개인정보 차단·paused/error 가드·같은 계정의 검색 조건 보존·계정 전환 캐시 정리와 기존 단위/모의/실제·모바일 시나리오를 유지한다. 서버 제품·API/ERD·Flyway·의존성/lock·CI/예약 정책도 이번에 추가 변경하지 않는다.

| 실행 | 실제 결과 |
|---|---|
| 기준481의 `npm ci`·`npm test -- --maxWorkers=1` | fresh install/Node4+Vitest145 PASS. 통합 후 프론트 전체 바이트 동일 확인 |
| 통합 작업트리 `./gradlew compileTestJava --no-daemon --console plain --max-workers=1` 및 로컬 JVM 제한 | PASS,8초·compileTestJava 실제 실행. 테스트 실행 성공이 아닌 컴파일 결과 |
| `npm run typecheck`·`npm run lint`·`npm run build` | 모두 exit0 |
| `./node_modules/.bin/playwright test --config <로컬 검증 설정> --workers=1` | 모의22개 PASS. 원본 설정/소스 불변·전용4198/절대testDir/outputDir·비모의 실API 역프록시 차단 설정 |

명령은 프론트 관련 `frontend/`, 컴파일은 `backend/`에서 실행했다. 컴파일은 `JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=2 -XX:+UseSerialGC -Dspring.test.context.cache.maxSize=1`, Gradle `-Dorg.gradle.jvmargs=-Xmx256m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2`를 추가했다. 검증은 CPU affinity2/worker1로 Java와 브라우저를 순차 실행했다. 단계별 명령 배열·UTC·종료 코드·기준HEAD 및 MERGE_HEAD·로그·보존 지문은 로컬 `studyroom-pr23-cc07-cc12-sync-20261226-evidence`에 보관한다.

기준 프론트 검사 구간은 `2026-12-26T14:13:09.994672+00:00`~`2026-12-26T14:13:38.248818+00:00`, 통합 후 컴파일은 `2026-12-26T14:14:50.734235+00:00`~`2026-12-26T14:14:59.023859+00:00`, 나머지 프론트/모의는 `2026-12-26T14:16:39.244699+00:00`~`2026-12-26T14:17:14.953085+00:00`다. 새 커밋 생성 전 기준HEAD481+MERGE_HEAD25의 작업트리에서 검증한 결과이며 최종 커밋 CI와 구분한다.

로컬 PG/전체 서버 suite·실제 서버 Playwright는 **NOT RUN**이다. 최근 native-thread EAGAIN 및 Docker 연결 중단/미리보기 복구 이력 때문에 기존 서버를 중지하거나 고부하 검사를 반복하지 않았다. 새 통합 HEAD의 CI5에서 전체 서버 test/JAR·Compose·Vitest145·실제 PostgreSQL/JAR Playwright27·모의22의 최신 주요 단계와 원시 로그를 확인한다. 실제 최종 결과는 PR23 검사 탭과 [이슈22](https://github.com/goyoomin/study-room-reservation-system/issues/22)를 따른다.

PR34의 같은 운영자 재확인 시 제한 작성 초안 소실 P2는 별도 수정 요청 상태다. 이 통합은 해당 수정이나 전체 A11/운영 수용·사람 승인·실제 dev 병합·배포의 완료가 아니다. 기존 개인정보 가드와 모든 화면을 보존한 Draft 검토 후보이며, 기존 미리보기 source/JAR·계정/데이터·현재 연결 설정을 바꾸지 않는다.
