# A10 운영 제한 검증 기록

## 2026-12-22 UTC 로컬 작업 트리

- 기준: dev `6985a5f3ccfbfb8d6f059685a436f4fe5ef2f228` 위 A10 개인 브랜치 미커밋 작업 트리. Linux ARM64, Java 21, Node 24, PostgreSQL Testcontainers. 운영 DB·기존 서버는 변경하지 않았다.
- `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 221건 성공, 실패·오류·건너뜀 0. 종료 과정에 일부 커넥션 풀 종료 대기 경고가 발생했지만 명령은 성공했다.
- A10 입력 검증 단위 검사를 먼저 작성했을 때 구현 클래스가 없어 컴파일 실패했으며 구현 후 3건 성공했다. 서버 API 검사는 등록·목록·비활성 룸 해제·반복 해제·권한·CSRF·기존 예약 및 제한과의 겹침·인접 범위·비활성 룸 등록 거절을 포함한다.
- 별도 DB 연결이 룸을 잠근 상태에서 제한 생성 두 요청의 잠금 대기 2건을 확인하고 해제했다. 201 한 건과 409 `CLOSURE_CONFLICT` 한 건, 활성 제한·감사 각 한 건을 검증했다. 감사 INSERT 실패 시 전체 롤백과 안전한 500, 잠금 시간 초과 시 503 및 DB 불변도 확인했다. 이 검사는 MockMvc와 실제 PostgreSQL을 사용했으며 A07의 실제 HTTP 예약 생성과의 경합을 대체하지 않는다.
- `npm run typecheck`, `npm run lint`, `npm test`, `npm run build`: 타입·린트·빌드 성공, Node 4건·Vitest 50건 성공. 동일한 lock 파일의 기존 의존성을 재사용했으며 독립 `npm ci`를 실행한 결과는 아니다. 프론트 검사는 변경 전 TS 파라미터 속성 오류를 수정한 뒤 통과했다.
- `python3 backend/scripts/verify_auth_e2e.py`: 격리된 실제 PostgreSQL·서버 JAR·Jupyter 하위 경로에서 Chromium 데스크톱/모바일 15건 성공. ADMIN의 제한 등록·해제와 DB 상태, 비로그인·USER의 운영 API 차단을 포함한다. 초기 모바일 검사는 화면의 최소 너비 문제로 시간 초과했고 레이아웃을 수정한 후 재실행했다.
- 최초 전체 서버 검사는 기존 룸 테스트 컨테이너의 RootlessKit 포트가 이미 사용 중이어서 211건 중 초기화 실패 1건으로 종료됐다. 다른 프로세스를 종료하지 않고 전체 명령을 재실행해 위 221건이 통과했다. 초기 실패를 성공으로 계산하지 않았다.
- A07 예약 생성·A08 취소와의 실제 API 경합, A08/디자인 PR #33과 공통 메뉴·라우터 최종 통합, PR CI·송원진 리뷰는 미실행이다.

## 가용성 및 A07·A08 임시 통합 — 2026-12-22 UTC

- A10 `40cdf34` 위에서 `ClosureApiTest`를 확장했다. 공개 가용성 HTTP가 제한 전에는 10:00/10:30 슬롯을 제공하고 제한 등록 중에는 제외하며 해제 후 다시 제공하는 것을 실제 PostgreSQL로 확인했다. `./backend/gradlew -p backend test --tests 'com.studyroom.closure.ClosureApiTest' --no-daemon --console plain --max-workers=2`: 7건 성공. 앞 절의 전체 221건 실행 이후 추가한 단일 테스트이며 221건에 포함하지 않는다.
- 별도 검증 작업공간에서 A10 `40cdf34`와 A07 PR #21 `a6aa2b18e160b1956e485678c148e0c5c38b71ee`를 임시 결합했다. 두 실제 인증 HTTP 요청이 같은 룸 행의 잠금을 기다리는 것을 별도 PostgreSQL 연결로 확인한 뒤, 예약 생성과 제한 등록 중 먼저 대기한 요청을 바꾸어 실행했다. 제한 선행 시 제한201/예약409, 예약 선행 시 예약201/제한409, 최종 ACTIVE 교차 겹침0 및 감사 결과를 확인했다. `ReservationCreateApiTest.bookingAndClosureCannotBothWin` 2건 성공.
- 같은 임시 공간에 A08 PR #31 `d7135509d9dea1e5f4ef814f6249749783aee7ef`의 백엔드 변경을 추가해 실제 HTTP 예약 취소와 제한 등록을 각각 먼저 대기시켰다. 취소 선행 시 취소204/제한201, 제한 선행 시 제한409/취소204이며 예약 CANCELLED·취소자 및 제한/감사 상태를 확인했다. `ReservationCreateApiTest.cancellationAndClosureCannotOverlap` 2건 성공.
- 이 네 경합 테스트는 임시 작업공간에서만 실행했으며 A10 PR 코드나 CI에 포함되지 않았다. A07/A08 승인·병합 후 테스트를 정식 코드에 반영하고 실제 최종 통합 커밋에서 재실행해야 한다. 임시 결합은 화면의 최종 통합·운영 배포·상대 승인을 의미하지 않는다.

- 2026-12-22 UTC 추가 경계 검사: ADMIN·CSRF가 유효해도 `text/plain`의 JSON 모양 POST는 415이고 제한·감사 기록이 바뀌지 않았다. 같은 `ClosureApiTest` 8건을 재실행해 모두 성공했다. 위 전체 221건 이후 추가한 검사다.

## A08 병합 후 최신 dev 통합 — 2026-12-24 UTC

- A10 `38f71572c9dd1d834952368644e774a54f9e9a2c`에 dev `f1f3077c7f210baff463cce8a7842a17565547b9`를 병합 중인 작업 트리. 협업 이력·모바일 검사 목록·라우터·인증 메뉴의 양쪽 변경을 보존하고 공통 `useVerifiedSession`을 재사용했다. A08의 내 예약과 A10의 운영 제한 경로 모두 유지한다.
- `ClosureCancellationRaceHttpTest`는 실제 HTTP 서버·별도 로그인 세션·PostgreSQL 연결과 룸 행 잠금 대기를 사용한다. 취소 우선 204/제한 201, 제한 우선 409/취소 204를 검증하며 취소자·최종 예약/제한·감사와 활성 교차 겹침 0을 확인한다. 두 경우 모두 성공했고 정식 테스트 파일에 포함한다.
- 첫 `clean test bootJar --no-daemon --console plain --max-workers=2`는 시스템의 native thread 한도로 230건 중 3건이 실패하고 테스트 프로세스가 중단됐다. 재시도는 테스트 중 Docker 소켓을 찾지 못해 실패했다. 현재 소켓 경로로 제한해 재시도했을 때는 Testcontainers 보조 정리 컨테이너(Ryuk) 기동이 실패했다. 이 실패들을 성공으로 기록하지 않는다.
- `TESTCONTAINERS_RYUK_DISABLED=true JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1' ./backend/gradlew -p backend clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 236건 성공, 실패·오류·건너뜀 0. 보조 정리 컨테이너만 비활성화했으며 테스트 DB는 실제 Testcontainers PostgreSQL이다. 실행 후 Testcontainers 레이블의 잔여 컨테이너가 없음을 확인했다.
- 프론트 `npm test`: Node 4건·Vitest 64건 성공. 타입·린트·빌드 성공. 기존과 동일한 lock 파일의 로컬 의존성을 재사용했다. 다른 탭에서 ADMIN 권한이 사라진 경우 서버 재확인 전 내용을 숨기고 이전 계정 제한 캐시를 제거하는 검증을 포함한다.
- 실제 PostgreSQL·JAR·Jupyter 경로 Playwright 17건 성공(데스크톱/모바일 내 예약·관리 룸·운영 제한 포함). 기존 모의 API 반응형 검사 9건, OpenAPI/문서 검사 및 PR 경로 규칙 7건 성공. 실제와 모의 브라우저 결과를 구분한다.
- A07 PR #21의 실제 생성과 제한 등록 경합은 기존 임시 결합에서만 확인했다. A07의 새 head 및 최종 dev 병합 후 정식 테스트에 반영해야 한다. PR 원격 CI·상대 리뷰는 미실행이다.

## 운영 제한 분 단위 정책 변경 — 2026-12-25 UTC

- 기준 A10 PR #34 head `26c7c970c6f3b91169addaff37f8050b3fe20a14` 위 정책 변경 작업 트리. 송원진의 자율 설정 제안에 대해 고유민이 분 단위와 최대30일 제한 해제를 선택했다. 새 변경의 상대 리뷰는 아직 확인되지 않았다.
- 기존 정책에서 1분 구간·30일 초과 구간과 5분 부분 제한의 가용성 검사를 먼저 실행해 두 검사가 실패함을 확인했다. 서버의 30분 경계·최소30분·최대30일 조건을 제거하고 초·소수초가 0인 분 단위와 미래 시작·정방향 구간을 확인한다.
- 실제 PostgreSQL API 검사에서 1분·30일 초과 제한 성공, 초·소수초·현재 시작·동일/역전 종료 거절, 5분의 부분 제한이 겹치는 30분 가용 슬롯만 차단되고 해제 후 복구되는 것을 확인했다. 일반 사용자 예약의 30분·3시간·14일 정책은 바꾸지 않았다.
- `TESTCONTAINERS_RYUK_DISABLED=true JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1' ./backend/gradlew -p backend clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 239건 성공, 실패·오류·건너뜀 0. 최초 전체 실행은 별도 룸 테스트 컨테이너가 RootlessKit 포트 충돌로 시작하지 못해 229건 중 1건이 실패했고 전체 재실행이 성공했다. Ryuk 보조 컨테이너는 로컬 환경 문제로 비활성화했고 실제 DB를 대체하지 않았다.
- 프론트 `npm test`: Node 4건·Vitest 64건, 타입·린트·프로덕션 빌드 성공. 기존과 동일한 lock 파일의 로컬 의존성을 재사용했다. 실제 PostgreSQL/JAR/Jupyter 경로 Playwright 17건 성공. 모바일·데스크톱에서 17:05~17:06 제한 등록·해제와 DB 경과 60초를 검증했다.
- `python3 scripts/validate_docs.py`와 `python3 -m unittest discover -s scripts/tests -v`: 문서/API 검사와 PR 경로 규칙 7건 성공.
- 별도 임시 공간에서 변경한 A10 서버와 A07 PR #21 `5479848586f0781cb24c11e9de8c87503490059b`의 백엔드만 결합했다. 10:00~11:00 예약과 일부만 겹치는 10:05~10:06 제한 등록을 실제 HTTP와 별도 PostgreSQL 연결로 경합시켜 양쪽 우선 순서 2건을 검증했다. 성공/409·최종 예약/제한·감사 및 활성 교차 겹침 0을 확인했다. 이 테스트는 PR 정식 코드에 포함되지 않았으며 A07 병합 후 다시 추가하고 최종 통합본에서 검증해야 한다.


## PR #33 병합 후 dev 충돌 해결 — 2026-12-26 08:17 UTC

- 기준 A10 `ab28dc940add50c77ffb408a132846e305bc59ef`과 dev `bdbc49eaa7fcc9fdf55a0014595e854eb29b733a`, 검증 당시 staged tree `7c30a2a40de48b8a57ee8cb5cbf35fd908865d57`. 이후 이 결과 기록만 추가했다. 인증 메뉴에 내 예약·룸 관리·운영 제한과 디자인을 함께 보존하고 두 부모 협업 문서의 비어 있지 않은 행 누락 0을 확인했다.
- `TESTCONTAINERS_RYUK_DISABLED=true JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=2 -Dspring.test.context.cache.maxSize=1' ./backend/gradlew -p backend clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 기반 서버 전체 239건, 실패·오류·skip 0. 로컬 자원 제한과 Ryuk 비활성 조건은 원격 CI와 구분한다.
- `npm --prefix frontend run typecheck`, `lint`, `test`, `build`: Node 4건·Vitest 70건, 타입·린트·빌드 통과. 같은 lock 파일의 기존 로컬 의존성 사용. 운영자 메뉴 세 경로를 함께 확인하는 회귀를 추가했다.
- 격리 PostgreSQL/JAR/Jupyter 경로의 `python3 backend/scripts/verify_auth_e2e.py`: 데스크톱·모바일 17건 통과. 모의 API 기반 `npm run test:browser -- --workers=1`: 반응형·디자인 12건 통과. 로컬 Chromium·라이브러리·폰트 경로 및 CPU 2 사용.
- 문서/API 계약 및 PR 경로 정책 테스트 7건 통과. 송원진 재리뷰·새 커밋의 원격 CI와 A07 정식 통합은 별도다.
