# A09 운영자 예약 현황 검증 기록

작성·실행 송원진. 아래 초기 기록은 당시 상태이며 최신 통합 결과는 마지막 절을 따른다. 최초 2026-12-15 UTC, 기준 dev243af0b, branch wonjin/feature-a09-admin-reservations.
선행 PR21 head49eb065의 원본 작성자/커밋을 보존해 개인 merge한 통합 기준a8aab80이다. 선행 승인/병합 완료 주장은 하지 않는다.
API 제품431f6de, 첫 화면 제품b50c74f. 후속 보완·최종 제품 SHA와 원격CI 상태는 제출 시 기록한다.

## 실행 환경과 명령

Linux ARM64/Jupyter, Java21.0.13.1+2·Boot4.1.3·Gradle9.9.3, Node24.22.2/npm11.19.1,
Testcontainers 실제 PostgreSQL17.12 고정digest, Playwright1.65.2/Chromium159.
전용 Rootless Docker와 사용자 캐시의 폰트/라이브러리를 사용했고 시스템 패키지·운영 DB는 변경하지 않았다.

- 서버: `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain`
  (DOCKER_HOST 및 Testcontainers host/socket override를 기존 전용 환경에 지정).
- 프론트: frontend에서 `npm ci`, `npm test`, `npm run typecheck`, `npm run lint`, `npm run build`.
- 실제 브라우저: `python3 backend/scripts/verify_auth_e2e.py` (Docker·사용자 Chromium 폰트/라이브러리 환경).
- 모의 반응형: frontend `npm run test:browser -- --workers=1`.
- 문서: `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v`.

## 실제 결과·실패와 보완

- 16:24~16:26 통합 기준 전체 서버227건 clean test bootJar 성공74초, Node4+Vitest43 성공.
- 신규 API 첫 테스트는 잘못된 취소 주체 fixture가 DB CHECK를 위반해 실패했다. 본인 취소 규칙에 맞춰 고친 뒤 기능 부재404 대200 실패를 확인했다.
- API 입력/경계/조회/권한37건을 추가했다. 예상 밖 SQL오류503을500으로 구분하는 회귀도 RED→GREEN 확인했다.
- DB중지 검사의 Order999가 미지정 테스트보다 먼저 실행돼 나머지 연결이 실패한 전체 실행은 성공으로 기록하지 않는다.
  중지 검사를 마지막 OrderMAX로 옮긴 뒤 전체 서버264건(기존227+신규37) 성공89초, 실패/오류/skip0·실행JAR 생성.
- 프론트는 모듈 부재 RED 이후 첫21/24 성공. 나머지는 테스트의 staleTime0과 실제앱30000 불일치/비동기 캐시 알림 대기 및 option과strong 중복 탐색을 바로잡았다.
  Node4+Vitest67·타입·린트·빌드 성공. 중간 잘못된 USER→ADMIN test cast와 effect 동기 setState lint는 보완 후 재실행했다.
- 실제 E2E 첫 실행은11성공·신규desktop/mobile2실패: 정렬의 getByLabel exact 탐색 timeout. 실제 접근성 트리에 combobox '정렬'을 확인해 역할/이름 탐색으로 교정했다.
  승격 후 기존 세션 철회 확인도 명시적으로 거친 뒤 로그인한다. 제품 검색·페이지까지는 첫 실행에서도 확인됐지만 전체 성공으로 세지 않는다.
  보완 후13건 성공40.0초·예약 최종2행/회원2명 확인.
- 같은 조건 검색이 staleTime 캐시만 재사용하는 문제를 새 회귀1건 RED로 확인해 exact query 무효화를 보완했다.
  Node4+Vitest68·타입/린트/빌드 성공. 이 보완 후 브라우저 재실행에서 임시PG가 실행 도중 종료되어 실패했다.
  컨테이너는Exit255/OOMKilled=false, PG로그smart shutdown/administrator command이며 cgroup OOM·PID실패 기록은0이었다.
  종료 요청의 호출 주체는 확인하지 못했다. 이후 실패를 성공으로 세지 않고 실행기를 중단해 임시 자원을 정리한 뒤 동일 소스를 새 DB에서 재실행해13건 성공(실제 시간은 아래 최종 제출 기록)·예약 최종2행/회원2명을 확인했다.
- 별도 임시 DB, 가상12룸·35,040예약의 실제 SQL EXPLAIN ANALYZE: 룸 하루8행 반환1.303ms, 기존 reservations_room_id_index 2회 사용.
  전체90일 검색 첫20행 반환8.113ms·순차 스캔. 새 인덱스 없음. 작은 가상 데이터의 단발 측정이며 부하 성능 보장이 아니다. 임시 컨테이너 정리 완료.

## 미실행·남은 위험

상대 승인·선행 병합·실제 학교 SSO/Windows/운영 HTTPS·A08/A06/A10 제품 연동·운영 배포는 별도다.
실제시간·200인시 준수·공동 승인 완료를 허위 기록하지 않는다. 기존 개인 checkout·미커밋 초안·미리보기·DB를 보존한다.
Gradle10 예정 제거/테스트 JVM CDS/Playwright 색상 환경변수 경고는 오류·skip 성공으로 숨기지 않는다.


## 최종 검토·제출 기록

최종 제품 SHA `0ff1ff3312c78b886e5b9adaeff19adb1ceaadac`. 이후 제출 커밋은 문서만 변경한다.
독립 읽기 전용 전체branch 검토1회에서 Critical0/Important1/Minor0. 코드/API/계획/XML·로그·QueryClient 메모리 재현까지이며,
리뷰자가 서버/브라우저·전체 빌드를 재실행한 것은 아니다. 상대 승인도 대신하지 않는다.

Important: auth/me가 먼저 세션 변경을 감지하고 운영 검색 화면이 닫힌 경로에 이전 이름 캐시가 남았다.
null/USER/다른ID3건과 화면 밖 진행 중 개인 요청 취소1건이 실제 RED, 취소된 옛 인증 응답이 새 계정 결과를 지우지 않는1건도 추가했다.
공통 session.ts에서 개인정보 query 취소/제거 후 새 세션을 반영하고 auth/api.ts의 me에도 AbortSignal을 연결했다.
수정 후 Node4+Vitest73·타입/린트/빌드 성공, 최종 실제PG/JAR/Jupyterprefix Chromium13건 성공39.8초,
최종 활성 예약2행/회원2명·중복 추가 저장0, 모의 반응형6건 성공2.4초다. 서버 Java/테스트는431f6de 이후 변경하지 않았다(264건 성공).
한 번의 수정 패스이며 두 번째 독립 리뷰는 추가하지 않았다. 공통 영향은 이슈22에 수정 전 갱신했다.

별도 미리보기의 첫 로그인 smoke는 DB 중지로 실패했다. admin/booking PG도 테스트 PG와 동일16:42 종료였고,
더 오래된 auth/availability PG는전일 종료였다. 종료 호출 주체는확인되지 않았다.
자기metadata/PID/JAR를대조한 뒤 해당가상 컨테이너만start했고 보존 데이터를재seed하거나수정하지 않았다.
재시작으로변한ephemeral DB포트는각자기backend환경만맞춰재시작했다. 호스트서비스/타인계정/개발DB변경은없다.
복구 후 admin/booking/availability 실제룸조회200, 기존auth 가상계정실제로그인200을확인했다.
신규미리보기는 실제운영자로그인→23건→룸필터21건→다음1건→비활성룸취소1건,
375/1280px가로넘침0·JS오류0·화면캡처확인으로성공했다. 학교SSO경유는대신검증하지않았다.

최신head 원격CI5개와초안PR/상대승인상태는제출후이슈와로컬제출영수증에기록한다. PR병합/운영배포는수행하지않는다.


## 로그인 영역 중앙 정렬 후속 보완 — 2026-12-15T17:21:13.188111+00:00

사용자가 로그인 영역의 정렬을 지적했다. 검증 대상은 기존headb0693cb 이후 auth.css 1행 변경 작업 트리다.
수정 전1280px에서 인증패널 left0/right768/중앙편차-384px,375px에서좌우여백0을 실제Chromium으로 확인했다.
width100%·margin-inline:auto·기본좌우padding1.5rem으로 수정했다. 기존320px의1rem규칙은 유지한다.
수정 후 로그인/회원가입/내 계정 각1280/375/320px 총9화면에서 중앙편차0·가로넘침0,
좌우여백은각408/24/16px로일치했다. 캡처로데스크톱로그인화면도확인했다.
frontend lint·build(타입검사포함)성공. CSS정렬수정에별도영구단위테스트는추가하지않고실제화면검증으로확인했다.
인증로직·DB·의존성은변경하지않았다. 최종커밋SHA/동일headCI는PR23과로컬제출기록에고정한다.

## 최신 예약 생성 선행 통합 회귀 — 2026-12-18 UTC

기존 admin 미리보기는 원래 worktree/headEBee에서 계속 실행하고 별도 동기화 공간에서 검증했다. task cwd가 비Git이어서 관리형worktree 생성이 실패한 직전 동일환경의 근거를 참고해 기존cache선호의 수동worktree를 사용했다.
기준선: 이전 head `ebeefb515610ef16136cbe06ca1df1e1c4e1e9a9`의 실제PG `AdminReservationApiTest`37건(실패/오류/skip0·23.65초/exit0), 새npm ci·Node4+Vitest73 성공.

선행 `afcad9b466c20c1ce7aa01a836ed80dfcc2b1bf5`를 원본 이력으로 통합한 제품 SHA: `836216185f509e56bc955defc0b472bd2ef9cf98`. 최신 devc218ec97/PR17b3c8195/PR1900acc19를 포함한다.
협업 문서1개 충돌은 A09 고유 기록과 선행 이력을 모두 보존했다. 서버/프론트 실행 코드·개인정보 캐시 제거/옛인증응답보호·검색/예약·모바일/E2E13개 실행기는 이전A09와 바이트 단위로 같다.
비문서 변경은 기존 운영 예약 경로401 단언1개와 frontend lock이다. 직접의존성·서버lock·Flyway는 불변이다.
간접 tinyexec1.4.0→1.5.1, tldts/tldts-core7.6.4→7.6.6은 PR19/21에서 확인한 원래 잠금파일과 맞췄다. 전체파일·package버전맵·npm 오프라인 잠금파일 검증 후 새npm ci를 실행했다.

| 검증 | 명령/범위 | 실제 결과 |
|---|---|---|
| 서버 전체/JAR | `./backend/gradlew -p backend clean test bootJar --max-workers=2 --no-daemon --console plain` | PASS264건·실패/오류/skip0·84.12초·exit0 |
| 프론트 독립 설치·테스트 | `npm ci --no-fund`, `npm test` | PASS Node4+Vitest73·각exit0 |
| 타입·린트·빌드 | `npm run typecheck`, `npm run lint`, `npm run build` | 각각PASS·exit0 |
| 실제 인증/룸/가용성/예약/운영조회 | `python3 backend/scripts/verify_auth_e2e.py` | PASS13·39.8초·실제PG/JAR/Jupyter경로Vite/Chromium·최종ACTIVE2/회원2/중복저장0 |
| 모의 반응형 | `npm run test:browser -- --workers=1` | PASS6·2.5초·실제검사후순차실행 |
| Compose | `python3 backend/scripts/verify_compose.py` | PASS3·정상/행값차단/잘못된암호구분 |
| 문서/명세·PR규칙 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v` | PASS20동작/23스키마/16계약·규칙7 |
| 원래 미리보기·원본 보존 | metadata 바이트대조·원래source/head/clean·rootstatus·UI/health | 원래EBee clean/metadata동일·양쪽200/원본미추적8개유지 |

환경: LinuxARM64/Java21.0.13.1+2/Gradle9.9.3/Node24.22.2/npm11.19.1/고정PG17.12/Playwright1.65.2.
로컬은 CPU2/Gradle worker2와 `JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1`을 명시했다. 이전 PR21의 로컬 자원 문제 조사에 따라 사용하지 않는 Spring test context 누적을 줄인 조건이며 제품 코드/검사/동시성 호출을 바꾸지 않았다.
이 A09 작업의 기준선과 통합후 로컬명령은 모두 성공했고 실패/skip을성공으로계수하지않았다. 원격CI는 캐시한도 없는 일반설정의 전체명령을 같은 최종head에서 별도 확인해 PR23 Checks/이슈22에 기록한다.
기존 개인Docker소켓과브라우저 라이브러리/폰트캐시를 사용했으며 호스트서비스 설치/재시작·기존서버재기동·계정/개발운영DB변경은 없다. Gradle10예정제거·JVM CDS·색상환경 경고는 그대로 구분한다.
확인 UTC: 2026-12-18T06:46:17.068063+00:00. 명령별시작/종료/실제SHA/환경/exit code를 근거에 보관했다. 새독립리뷰를파견했다고기록하지않으며 이전개인정보캐시 회귀를 포함한전체suite를실행했다. SQL/인덱스는불변이므로이전EXPLAIN측정을새측정으로기록하지않는다.
PR10/12 승인·병합은확인됐지만 PR17/19/21 승인·실제병합은별도여서 PR23DRAFT를유지한다. A06/A08/A10의실제제품연동·전체A11/A12·운영부하/학교SSO/Windows/운영HTTPS는별도다. 자기승인·PR병합·배포는수행하지않았다.
