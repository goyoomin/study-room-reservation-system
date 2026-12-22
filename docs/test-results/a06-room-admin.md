# A06 룸 관리 로컬 통합 검증 기록

- 기준: dev `c218ec97bd9d17610fe3bf64d0fa4a6bfff2ba94` 위 고유민 미커밋 작업 트리. PR 승인이나 병합을 의미하지 않는다.
- 2026-12-18 UTC, Linux ARM64, Java 21, Node 24.22.2/npm 11.19.1, 격리된 PostgreSQL 17 계열, Chromium headless shell 1254.
- 백엔드 `./gradlew clean test bootJar --no-daemon --console plain --max-workers=2`: 총 150건, 실패·오류·건너뜀 0. 실제 HTTP 세션과 DB에서 익명401, USER403, ADMIN 허용, CSRF 누락403, 감사 작업자 및 권한 변경 후 세션 무효화를 확인했다. 이전 임시 테스트 보안 체인을 쓰는 검사는 실제 세션 검증과 별도로 유지한다.
- 프론트 `npm test`, `npm run typecheck`, `npm run lint`, `npm run build`: Node 4건 및 Vitest 34건 통과, 타입·린트·빌드 성공. `npm ci`는 새 폴더의 설치가 오래 걸려 두 번 중단했다. 기존 A06의 package-lock과 최신 dev 잠금 파일이 바이트 단위로 동일함을 확인하고 기존 node_modules를 로컬 링크로 사용했다. 새 `npm ci` 성공으로 기록하지 않는다.
- `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -q`: API/문서 검사 및 PR 경로 7건 통과. 이 기록 추가 후 재실행하여 통과했다.
- `npm run test:browser -- --workers=1`: 기존 headless Chromium 1254와 로컬 라이브러리·폰트 설정 후 9건 통과(관리 3·공개 6, 320/375/1280px). 모의 API 결과다. 최초 실행은 기본 브라우저가 없어 9건 모두 시작 실패했고, 기존 브라우저로 재시도한 실행은 폰트 미설정으로 중단했다.
- `python3 backend/scripts/verify_auth_e2e.py`: 임시 PostgreSQL·JAR·주피터 하위 경로·실제 HTTP·Chromium에서 7건 통과. 관리 룸 로그인·등록·수정·비활성화·재활성화를 데스크톱·모바일에서 확인했다. 첫 실행은 신규 테스트가 기존 최초 운영자 생성과 충돌하고 모바일에서 중복 문구 선택에 실패하여 5통과/2실패했다. 검사 순서와 해당 룸으로 선택 범위를 고친 뒤 격리 DB에서 전체 재실행했다.
- 브라우저 테스트의 관리자 승격은 실행기가 만든 이름이 검증된 임시 컨테이너의 가상 계정에 한정된 SQL이다. 실제 계정 관리 명령 테스트도 기존 E2E에 별도로 포함된다.
- A07 예약 생성 API와의 실제 HTTP 경합, A05 공개 가용성 화면과의 통합, 학교 SSO/운영 환경, 최종 원격 CI 및 팀원 리뷰는 미완료다. 기존 A06 원본 폴더와 운영 DB를 수정하지 않았다.

## PR 제출 전 재검증 — 2026-12-18 04:21~04:24 UTC

- 동일한 dev 기준과 제품 작업 트리에서 백엔드 `clean test bootJar --no-daemon --console plain --max-workers=2`: 150건, 실패·오류·건너뜀 0, exit 0.
- `npm test`, `npm run typecheck`, `npm run lint`, `npm run build`: Node 4건·Vitest 34건 및 타입·린트·빌드 통과, exit 0. 앞서 기록한 기존 의존성 링크를 사용했다.
- 문서 검사 및 경로 규칙 7건 통과. 실제 서버·임시 PG 브라우저 7건 통과, 모의 API 반응형 9건 통과.
- 재검증 중 두 브라우저 검사를 동시에 시작해 공통 결과 디렉터리가 겹칠 수 있음을 발견했다. 모의 검사는 7건 성공 후 의도적으로 중단했고, 실제 서버 검사를 마친 다음 모의 검사를 순차 재실행하여 9건 성공했다. 중단한 실행을 통과로 세지 않는다.

## 리뷰 보완 — JSON 숫자 정밀도 (2026-12-18 UTC)

- PR #30 송원진 리뷰의 원시 JSON 소수 정밀도 지적을 반영했다. 수정 전 HTTP 회귀 테스트에서 `1.0000000000000001`이 201로 수용되어 실패하는 것을 재현했다.
- A06 룸 관리 요청만 별도 JSON 파서로 소수를 BigDecimal 정밀도로 읽는다. 전역 매퍼와 다른 API는 바꾸지 않는다. POST `1.0000000000000001`, PATCH `100.000000000000001`은 400이고 DB 및 감사 이력을 변경하지 않는다. null·배열·숫자·깨진 JSON·뒤따르는 JSON도 400으로 검증한다.
- 수정 후 `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain --max-workers=2`: 152건, 실패·오류·건너뜀 0. 실제 PostgreSQL·ADMIN HTTP 검증 포함.
- 기존 `verify_auth_e2e.py`: 격리된 실제 PostgreSQL/JAR/Jupyter 경로 Chromium 7건 성공. 2026-12-18 06:18~06:21 UTC, Linux ARM64 / Java21. 실행 트리는 직전 `da121e4` 위 수정이며 커밋 전 검증이다.
- PR #21과의 실제 예약 생성 경합 및 A05 화면 최종 통합은 여전히 후속이다.

## PR #17 병합 후 dev 반영 (2026-12-18 UTC)

- dev `7da841ac8f8432a4e550fb2c81180a128f77f1ec`를 개인 브랜치에 통합하고 `docs/collaboration.md` 충돌에서 A06·A07 양쪽 기록을 보존했다. 검증 제품 트리 `7115f37eea7375e0e293478fdf3528ea731a8dc6`.
- 07:27~07:29 UTC Linux ARM64/Java21, 전체 `clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 192건, 실패·오류·건너뜀 0. 문서/API와 PR 경로 규칙 7건 통과.
- 격리된 실제 PostgreSQL/JAR/Jupyter 경로 Chromium E2E 7건 성공. 기존 프론트 코드는 이전 검증 커밋과 동일하다. A07 실제 예약 생성과의 경합 및 A05 화면 최종 통합은 여전히 후속이다.

## 리뷰 보완 — 쓰기 요청 Content-Type (2026-12-20 UTC)

- 송원진의 리뷰에 따라 ADMIN·CSRF가 유효한 상태에서 `text/plain`과 `application/octet-stream`의 JSON 모양 본문이 잘못 처리되는 문제를 HTTP 테스트로 재현했다. 수정 전 415 기대 검사는 실패했다.
- POST, 부분 수정, 상태 변경 세 경로에 `application/json` 입력 제한을 명시했다. 수정 후 각 경로에 대해 두 미디어 유형을 거절하는 총 6개 요청이 415이며 기존 룸·감사 기록이 변하지 않는 것을 실제 PostgreSQL에서 확인했다. 기존 JSON 및 숫자 정밀도 HTTP 테스트도 함께 통과했다.
- 실행: `./backend/gradlew -p backend test --tests 'com.studyroom.room.admin.RoomAdminApiTest' --no-daemon --console plain --max-workers=2`; Linux ARM64/Java21, 기준 `f626519` 위 수정 작업 트리. 전체 회귀 및 최신 dev 통합은 별도 실행한다.

## A05 화면 병합 후 A06 통합 (2026-12-20 UTC)

- dev `effc8ce00c88560a1ae53ed020c56aea29d5346d`를 개인 브랜치에 통합하면서 공동 문서·라우터·모바일 브라우저 설정 충돌을 해결했다. A05 가용성과 A06 운영자 경로·세션·양쪽 실제 브라우저 검사를 모두 보존했다.
- 03:20~03:23 UTC, Linux ARM64 / Java21 / Node24. `clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 212건, 실패·오류·건너뜀 0. 지원하지 않는 두 Content-Type과 쓰기 세 경로의 415 및 룸·감사 불변을 포함한다.
- `npm test`: Node4·Vitest45, 타입·린트·빌드 통과. 로컬에서는 병합 후 동일 잠금 파일을 가진 기존 의존성 링크를 사용했다. 독립 `npm ci`는 새 head CI에서 별도 확인한다.
- `verify_auth_e2e.py`: 격리된 실제 PostgreSQL/JAR/Jupyter 경로의 데스크톱·모바일 Chromium 11건 통과. 같은 세션에서 관리자 등록 → 공개 상세·가용성 조회 → 비활성화 후 공개 목록 제외 → 재활성화 후 목록 복구를 포함한다. 모의 API 반응형 9건은 별도 순차 실행해 통과했다.
- OpenAPI/문서 검사와 PR 경로 규칙 7건 성공. A07 실제 예약 생성과 룸 상태/정원 변경의 HTTP 경합은 여전히 미검증이다.

## A06·A07 임시 통합 경합 검증 — 2026-12-22 UTC

- A06 PR #30 `8e69d0a4b82e40a5dada33112c2ce1837b01ec35`와 A07 PR #21 `5764aba3be8ca4df2169533f19823d040d510308`를 별도 로컬 worktree에 임시 결합했다. 공동 협업 이력 충돌은 양쪽 기록을 보존하고 Playwright 모바일 설정에는 관리자·예약 검사를 모두 포함했다. 두 PR은 미병합 초안이며 이 작업은 승인이나 dev 병합이 아니다.
- 실제 PostgreSQL에서 별도 연결로 룸 행을 잠근 다음, 별도 인증된 USER 예약 생성 HTTP와 ADMIN 룸 변경 HTTP가 모두 잠금 대기하는 것을 `pg_stat_activity`에서 확인했다. 요청 순서를 바꿔 다음 4가지를 검증했다. 정상 응답, 거절 응답의 409와 오류 코드, 예약·룸·감사 기록을 확인했다.
  - 비활성화 선행: 관리 200, 예약 409 `ROOM_INACTIVE`, 예약 미생성.
  - 예약 선행 후 비활성화: 예약 201, 관리 200, 활성 예약 보존 및 룸 INACTIVE.
  - 정원 1명으로 축소 선행: 관리 200, 2명 예약 409 `ROOM_CAPACITY_EXCEEDED`, 예약 미생성.
  - 2명 예약 선행: 예약 201, 정원 축소 409 `ROOM_CAPACITY_EXCEEDED`, 정원 4명 및 예약 보존, 실패한 변경의 감사 기록 없음.
- `./backend/gradlew -p backend test --tests 'com.studyroom.reservation.create.RoomAdminBookingRaceTest' --no-daemon --console plain --max-workers=2`: 네 경합 모두 성공. 전체 `clean test bootJar`는 261건 성공·실패/오류/건너뜀 0. 테스트 종료 중 일부 커넥션 풀 종료 대기 경고가 있었으나 명령은 성공했다.
- 프론트 `npm test`: Node 4건·Vitest 59건 성공. TypeScript·ESLint·프로덕션 빌드 성공. 로컬은 동일 잠금 파일을 확인한 기존 의존성을 재사용했다.
- `python3 backend/scripts/verify_auth_e2e.py`: 격리 PostgreSQL·실제 서버·Jupyter 경로 Chromium 13건 성공. 데스크톱·모바일의 예약 생성과 별도 운영자 룸 등록/수정/상태 변경 흐름을 포함하며, 브라우저에서 두 기능의 동시 요청을 검증한 것은 아니다. 최종 DB는 활성 예약 2건·서로 다른 회원 2명으로 중복 저장이 없었다.
- 실행 환경은 Linux ARM64, Java 21, Node 24, PostgreSQL Testcontainers. 경합 테스트 코드는 위 두 PR이 합쳐진 로컬 임시 검증 공간에만 있으며 현재 PR 및 CI에는 포함되지 않는다. A07 병합 후 정식 테스트로 반영하고 실제 통합 커밋에서 다시 검증해야 한다. A08/A10과의 경합은 이 결과로 대체하지 않는다.
