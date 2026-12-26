# A05-3 API·화면 통합 검증

담당 송원진 / PR19 상대 승인 대기. 선행 PR12는 승인·병합됐으며 최신 실행 결과는 마지막 절을 기준으로 한다. 사용자 요청에 따라 실제 확인 가능한 화면을 연결했다.
검증한 구현 SHA: `d3086fd5f979b79c20968f268e2091b8b6cbe943`. 커밋 후 E2E7개를 다시 실행해18.3초 성공을 확인했다(UTC 확인 시각: 2026-12-14T08:27:40Z).

환경: Linux ARM64, Java21/Boot4.1.3/Gradle9.9.3, Node24/npm11, 실제 PG17.12,
Playwright1.65.2와 Chromium. 호스트 패키지·기존 개발 DB·실행 중인 기존 서버는 변경하지 않았다.

## 선행 통합과 기준 검증

개인 브랜치에서 PR #10·#8·#12를 원래 커밋·작성자를 보존해 반영했다.
App·보안·프론트 의존성/lock·Vitest·README 충돌을 해결하고 lock은 npm으로 재생성했다.
초기 회귀는 backend109개 중1개, FE18개 중5개가 실패했다.
기존 가용성 경로 401 기대는 A03에서 이미 공개된 경로여서 보호 운영 경로 검증으로 바꿨다.
룸 테스트는 추가된 auth/me 응답을 독립적으로 분리해 원래 룸 검증을 보존했다.
그 후 기준 backend109개·FE18개·Node4개 모두 성공했다.

## 실제 실행

| 검증 | 명령·방법 | 실제 결과 |
|---|---|---|
| API 테스트 우선 | `test --tests '*AvailabilityApiTest'` | 미구현 404 RED → 구현 후19개 GREEN |
| 전체 backend·JAR | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | 128개 성공, 실패·오류·skip0, 47초 |
| FE 테스트 우선 | 새 availability 테스트 | 모듈 부재 RED → 접근 이름 보완 후 GREEN |
| FE 전체 | `npm test` | Node4개 + Vitest29개 성공 |
| 타입·린트·빌드 | `npm run typecheck`, `npm run lint`, `npm run build` | 모두 성공, 검사 설정 완화 없음 |
| 실제 HTTP·DB·브라우저 | `python3 backend/scripts/verify_auth_e2e.py` | 7개 성공, 실패·skip0, 18.5초 |
| 긴 텍스트 | 이름50/위치100/설명1000 연속 문자로 실제 DB→목록→상세 | desktop/mobile2개 RED → CSS 보완 후 GREEN, 모바일320px |
| 선택 복원 오류 | 사라진 슬롯이 다시 열리는 모의 HTTP 응답 | 자동 재선택 RED → 선택 폐기 GREEN |
| 별도 미리보기 | 실제 가입→로그인→계정→로그아웃→룸상세→시간선택 | PASS, 375px/JS오류0, 화면·프록시API200 |

API 검사는 익명 조회, 정확한 큰 문자열 ID, 정책·서버 시각, 실제 활성 예약·제한 제외,
취소·해제 후22→26개 회복, 다일 제한에 의한 빈 결과, 비활성/없는 룸404,
날짜·ID 형식400/기간400, 실제 DB 중단503, 안전한 오류·no-store·개인정보 미노출을 확인했다.
FE는 날짜 변경·범위 제한·이전 응답 지연·빈 결과·404/503 재시도·선택 소멸/재등장을 검사했다.
E2E는 별도 관리자 JVM의 세션 철회와 기존 인증 desktop/mobile, 새 가용성 desktop/mobile,
최대 길이 텍스트 desktop/320px를 함께 검사했다.

실행에는 기존 전용 Docker 소켓과 Testcontainers 연결 설정을 사용했다.
브라우저에는 캐시의 런타임 라이브러리/폰트만 적용했다. 실행기가 만든 임시 자원은 종료 시 정리한다.
Gradle10 예정 제거·NO_COLOR/폰트 환경 등의 경고를 무경고 성공으로 기록하지 않는다.

## 최초 제출 시 한계와 남은 수용 조건

아래 선행 승인·병합 대기 상태는 당시 기록이다. PR12 병합 후 재검증 상태는 마지막 절을 따른다.

테스트용 모의 응답과 실제 DB·브라우저 실행을 구분한다. 실제 학교 SSO 경유 Windows 브라우저는
대신 조작하지 않았고, 사용자가 로그인한 Jupyter 접속 주소로 미리보기를 제공한다.
선행 PR 승인·최신 dev 반영과 통합 회귀는 아직 남아 있으며 새 PR은 초안으로 제출한다.
예약 생성/중복 쓰기 경합·취소/제한 변경 후 캐시 무효화는 해당 기능 구현 시 검증해야 한다.
현재 조회를 쓰기 무결성·예약 성공 보장으로 해석하지 않는다. [연결 계약](../a05-availability-ui.md).

## 독립 최종 검토 보완

변경19개파일과통합충돌해결분을별도검토했다. 중요1건은성공한가용성응답으로서울자정변화를감지하지못해날짜범위가전날에머무는문제였다.
미래날짜조회200상태에서 `2027-01-05T14:59:59Z`→`15:00:01Z`로변경되는회귀를추가해 min/max가1월6~19일로갱신되고기존선택이초기화되는RED→GREEN을확인했다.
수정코드 SHA: `4be17f30b19917e50ee5dd81719ff4d1dd8959f1`. 같은수정트리에서 FE29+Node4·타입·린트·빌드와 E2E7개(18.5초)가성공했다. 확인시각UTC:2026-12-14T08:35:01Z.

경미한후속제안1건: 세션철회로가용성GET에401을받으면현재는일반조회오류로표시한다. 다시조회하면공개조회로회복할수있지만,인증캐시갱신과세션종료안내는후속보강사항으로남긴다.
별도검토는선행PR의독립승인이나실제학교SSO/Windows조작을대신하지않으며,예약·취소·제한쓰기경합/변경후캐시무효화는후속수용조건이다.

## 제출 직전 선행 PR 갱신

검증 도중 유민이 PR8에 add6d79 모바일 보완을 올린 것을 확인했다. c430930에서 실제 원작성자 커밋을 개인 통합 브랜치에 반영했고 test:e2e/test:browser를 모두 보존했다. 독립 검토 이후 들어온 이 작은 차이는 원진이 직접 대조했으며 원본 PR 승인 완료로 기록하지 않는다.
추가된 룸 브라우저 회귀 6개는 인증/가용성 API 모의 경로를 분리해 통합 환경에서 실행하고 integration-test CI에도 포함한다. 최신 결과는 아래 후속 기록과 PR의 동일 head 검사에서 확인한다.

최신 통합 검증 코드SHA: `3c530a74b3cd4e00d659045c348dda1a0fa60600`. 유민 수정 반영 후 Node4+Vitest29/타입/린트/빌드 및 모의API 기반 룸 브라우저6개가 모두 성공했다(6개2.3초, 확인시각UTC2026-12-14T08:39:53Z). 실제PG 기반 통합7개와 구분하며 CI에서는 두 종류를 모두 실행한다.


## PR19 최신 선행 동기화 — 2026-12-15T17:30:15.722569+00:00

송원진, 기존PR19 headbb4ed46→최신Auth886cdcd(dev243조상포함)·Coreceaf858원본merge.
최초통합검증제품 `47f620a4f2fa9cc1f0bb80c1295ac1c90cbada05`(최신인증merge369e56b/코어문서merged785b5c/로그인CSS보완). 최종잠금파일보완과재검증은아래후속기록으로구분한다.
기존root·PR19미리보기5181·미커밋초안과다른원본branch를보존하고별도작업공간에서수행했다.
관리형worktree도구는현재cwd가Git저장소가아니어서실패했고기존git worktree방식으로격리했다.

- 충돌8파일에서양쪽기능을비교했다. 이전검증foundation adade3c의해당8개해결내용만재사용했다.
- 보안·Problemtype9필드·회원쿼리구독/메뉴전환·공개룸/가용성·단일Provider·TS/TSX를보존했다.
- 가용성룸993/긴텍스트룸994/인증룸995 fixture분리, 실제시나리오를desktop/mobile모두유지했다.
- `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain`: 내부Gradle BUILD SUCCESSFUL51초,XML142건/실패오류skip0을확인했다.
  처음실행한외부셸세션은143으로종료됐으므로종료코드0으로기록하지않는다. 같은트리에서 `test bootJar`를다시실행해
  6작업up-to-date·BUILD SUCCESSFUL3초/명령exit0을확인했다. 이두번째실행을142건의새재실행으로세지않는다.
- `npm ci`와 `npm test`: Node4+Vitest29성공. 첫전체셸은typecheck단계에서143으로종료되어성공으로세지않았다.
  이후 `npm run typecheck`/`npm run lint`/`npm run build`를실행해exit0·프로덕션빌드를확인했다.
- 실제PG/JAR/Vite/Jupyterprefix Chromium의 `python3 backend/scripts/verify_auth_e2e.py`:9건성공23.0초(인증/룸이동5+가용성/긴텍스트4).
- `npm run test:browser -- --workers=1`:모의API320/375/1280px6건성공2.9초. 실제E2E와구분한다.
- Java21/Boot4.1.3/Gradle9.9.3/Node24/npm11·LinuxARM64·기존고정PG17.12/Playwright1.65.2/Chromium159환경.
  Docker는전용소켓,브라우저는기존사용자폰트/라이브러리환경을사용했다. 운영/기존개발DB·호스트서비스변경없음.
- 기존Gradle10예정제거·JVM CDS·Playwright색상경고는남아있고실패/skip성공으로숨기지않는다.

이번검증은A05통합범위이며A07생성/A09현황기능검증과서로다른범위다. 학교SSO/Windows/운영HTTPS·상대승인/병합은후속이다.
원격headCI와실제mergeable여부는push후확인해이슈18/로컬제출기록에남기며병합자체는수행하지않는다.


### 잠금 파일 대조 후 최종 검증 — 2026-12-15T17:34:40.160266+00:00

의존성 대조에서 인증 브랜치의 잠금 파일을 합치며 tinyexec1.5.1→1.4.0, tldts/tldts-core7.6.6→7.6.4로
개발용 간접 의존성3개가낮아진것을발견했다. 버전불변검사실패를무시하지않고원래PR19잠금파일전체를복원했다.
`npm install --package-lock-only --ignore-scripts --offline`으로패키지관리자검증후전체패키지version맵이원래bb4ed46과같음을확인했다.
최종제품 `749d35aa2b64ca545dac3de5acaaf9a80272c48d`의package-lock/package.json/backend Gradle/lock/Flyway는원래PR19와diff0이다.

복원 후 `npm ci`/`npm test` Node4+Vitest29,타입·린트·빌드명령exit0. 제품JS/CSS빌드해시도직전과동일했다.
최종실제PG/JAR/Jupyterprefix Chromium9건성공21.7초,모의API320/375/1280px6건성공2.4초를다시확인했다.
서버Java·테스트소스는앞선142건/XML실패오류skip0검증이후변경하지않았다. 이전외부셸143과내부성공/후속exit0확인은위기록대로구분한다.
이후제출커밋은문서만변경하며, 실제원격CI/초안/충돌해소상태는PR19·이슈18/로컬제출영수증에기록한다.

## A03 병합 후 충돌 해소·최신 계산 조회 통합 — 2026-12-18 UTC

기존PR19/head `697a8bd89197bde23e1b48b0a1a65b49bfa37a96`, 최신dev `8b150161baba71f557f98ef6266716d62c2a6508`, 선행PR12 `1b84c095a9838855080657ab10c0eb52ecc2f68a`.
원격 PR19가 CONFLICTING임을 확인한 뒤 기존 격리 동기화 공간에서 표준 merge를 수행했다.
dev8b의 tree가 이미 반영한 원본Auth886과 같고 원본886/coreceaf가 PR19의 ancestor임을 먼저 입증했다.
7개 충돌 incoming을 원본Auth 파일과 각각 대조한 뒤 현재 가용성/인증/룸/검사를 보존했고, merge 전후 전체 파일 tree가 동일했다(이력 반영 `3fd02fa`).
최신PR12 통합에서는 협업 문서의 PR19/PR12 기록 두 부분을 모두 유지했다(제품기준 `9027b0e8b230e7cb820c6ad3454bda995c9bd467`).
가용성·인증·룸 코드와 테스트/CI/의존성·lock/Flyway를 포함한 모든 비문서 파일은 기존697과 같다. 새 기능이나 A07생성/A09는 가져오지 않았다.

| 검증 | 명령/범위 | 실제 결과 |
|---|---|---|
| 서버 전체·JAR | `./backend/gradlew -p backend clean test bootJar --max-workers=2 --no-daemon --console plain` | PASS142건·실패오류skip0·52초·exit0 |
| 프론트 | `npm ci --no-fund`, `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | PASS Node4+Vitest29·타입/린트/빌드,각exit0 |
| 실제 인증/룸/가용성 | `python3 backend/scripts/verify_auth_e2e.py` | PASS9개·21.4초·실제PG/JAR/Jupyter경로Vite/Chromium |
| 모의 룸 반응형 | `npm run test:browser -- --workers=1` | PASS6개·2.3초 |
| 기존 Compose | `python3 backend/scripts/verify_compose.py` | PASS3개·정상/오류행값차단/잘못된암호구분 |
| 문서/명세·PR정책 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v` | PASS20operation/23schema/16계약 및 규칙7개 |
| 기존 미리보기 보존 | 실행 전후metadata동일/UI/health | 양쪽200·기존프로세스/데모계정변경없음 |

환경: Linux ARM64/Java21.0.13.1+2/Gradle9.9.3/Node24.22.2/npm11.19.1/고정PG17.12/Playwright1.65.2.
서버는 개인 Docker 연결·ActiveProcessorCount2/Gradle worker2, 브라우저는 기존 개인 공유 라이브러리/폰트 캐시를 사용했다.
호스트 설치/서비스 변경·기존미리보기 재시작·기존개발/운영DB 변경은 수행하지 않았다. 기존 Gradle10 예정 제거·JVM CDS·색상환경 경고는 남아 있다.
이번 로컬 서버/프론트/실제브라우저/Compose 명령은 위 결과로 exit0이며, Git 충돌을 제품 테스트 실패로 계수하지 않는다.
확인 UTC 2026-12-18T02:50:31.908248+00:00. 최종 문서 커밋과 같은 SHA의 원격CI는 PR19 Checks/이슈18에 별도로 기록한다.
새 독립 리뷰를 파견했다고 기록하지 않으며, 원본 비교·파일tree 증명·기존 전체 회귀를 수행했다.
PR은 DRAFT로 유지하고 상대승인/선행PR12 실제 병합 후 회귀를 별도로 남긴다. 이 결과는 예약 생성/취소/제한 쓰기·전체A11/A12 완료나 운영 배포를 뜻하지 않는다.

## 선행 PR12 실제 병합 후 회귀 — 2026-12-18 UTC

송원진 실행. 고유민의 PR12 APPROVED 리뷰6404364676과 dev 병합(03:45:47 UTC)을 확인했다.
최신 dev `c218ec97bd9d17610fe3bf64d0fa4a6bfff2ba94`를 기존 PR19에 통합한 제품 SHA: `8b1286669efc002562e3c717e5ed67b86374f8e7`.
협업 문서의 PR19 고유 이력 두 절만 충돌했고 incoming에 새 내용이 없음을 확인해 모두 보존했다. 병합 전후 전체 파일 tree가 같다.
이번 작업의 최종 변경은 현재 선행 상태·검증 결과·협업 안내 세 문서뿐이다. API/화면/테스트/CI·의존성/lock/Flyway 정책은 변경하지 않았다.

| 검증 | 명령/환경 | 실제 결과 |
|---|---|---|
| 서버 전체/JAR | `./backend/gradlew -p backend clean test bootJar --max-workers=2 --no-daemon --console plain` | PASS142·실패/오류/skip0·52.25초·exit0 |
| 프론트 독립 설치 | `npm ci --no-fund` | PASS·exit0 |
| 프론트 테스트 | `npm test` | PASS Node4+Vitest29·exit0 |
| 타입/린트/빌드 | `npm run typecheck`, `npm run lint`, `npm run build` | 각각 PASS·exit0 |
| 실제 인증/룸/가용성 | `python3 backend/scripts/verify_auth_e2e.py` | PASS9·22.1초·실제 PG/JAR/Jupyter 경로 Vite/Chromium |
| 모의 룸 반응형 | `npm run test:browser -- --workers=1` | PASS6·2.4초·실제 검증과 순차 실행 |
| Compose | `python3 backend/scripts/verify_compose.py` | PASS3·정상/행값 차단/잘못된 암호 구분 |
| 문서/PR 정책 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v` | PASS20operation/23schema/16계약·규칙7 |
| 기존 화면 보존 | 기존metadata 바이트 대조·UI/health 조회 | metadata 동일·양쪽200·재시작/계정 변경 없음 |

실행 환경: Linux ARM64, Java21.0.13.1+2, Gradle9.9.3, Node24.22.2/npm11.19.1, 고정 PostgreSQL17.12, Playwright1.65.2.
개인 Docker 소켓·ActiveProcessorCount2/Gradle worker2와 기존 브라우저 라이브러리/폰트 캐시를 사용했다. 새 호스트 설치/서비스 변경은 없다.
실행 UTC: 2026-12-18T05:02:22.242368+00:00. 실제 명령별 시작/종료 시각·SHA·exit code와 로그는 로컬 검증 근거에 보관했다.
Gradle10 예정 제거·JVM CDS·색상 환경 경고는 그대로 구분한다. 실패·skip을 성공으로 계수하지 않았다.

PR12 승인·병합 대기와 그 이후 A05 회귀 조건은 이번 실행으로 해소했다. 최종 문서 SHA의 원격 CI 결과는 PR19 Checks와 이슈18에 확인 후 기록한다.
현재 작업은 코드 변경 없는 이력·문서 정리와 전체 회귀이므로 새 독립 리뷰를 파견하지 않았으며, 기존 검토와 이번 양쪽 파일 비교를 구분한다.
PR19의 고유민 승인·실제 dev 병합, A06/A08/A10 쓰기 후 캐시 통합, 예약 생성/경합·전체A11/A12·학교SSO/Windows 직접 조작·운영HTTPS/배포는 별도다.
원래 작업폴더의 untracked6·기존 실행 미리보기·데모 계정을 보존했다. 자기 승인/병합/배포/운영DB 변경은 수행하지 않았다.

## PR #17 병합 후 충돌 해결과 재검증 — 2026-12-18 UTC

- 고유민이 PR #19 원본 head `00acc193304a5661f9021ecd8683d1ef8a564c5b`에 dev `7da841ac8f8432a4e550fb2c81180a128f77f1ec`를 별도 검토 공간에서 통합했다. `docs/collaboration.md`의 A05·A07 기록을 모두 보존했다. 검증 제품 트리 `20e2a865ca886b22a480f88bf9c82079cbfc0535`이며 이후 문서 기록만 추가했다.
- 07:31~07:33 UTC Linux ARM64 / Java21 / Node24, `./gradlew clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 182건, 실패·오류·건너뜀 0, exit 0.
- `npm test`: Node 4건·Vitest 29건. 타입 검사·린트·프로덕션 빌드 및 문서/API·PR 경로 규칙 7건 통과. 동일 잠금 파일을 가진 기존 로컬 의존성을 링크해 사용했으며 새로운 `npm ci` 성공으로 기록하지 않는다.
- 격리된 실제 PostgreSQL·JAR·Jupyter 경로의 데스크톱·모바일 Chromium E2E 9건 성공. 가용성 API/시간 선택, 인증과 공개 룸 회귀를 포함한다. 로컬 headless Chromium 및 별도 폰트/라이브러리 경로를 사용했다.
- 예약 생성·취소·운영 제한 쓰기 후 캐시 및 실제 쓰기 경합은 후속 범위다. 새 head의 원격 CI와 상대 승인·실제 병합은 별도로 확인한다.
