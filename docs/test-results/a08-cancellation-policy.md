# A08 취소 판단 로컬 검증

- 기준: 2026-12-18 UTC, dev `c218ec97bd9d17610fe3bf64d0fa4a6bfff2ba94` 위 변경된 개인 작업 트리. Linux ARM64 / Java 21.
- `./backend/gradlew -p backend test --tests 'com.studyroom.reservation.cancel.CancellationPolicyTest' --no-daemon --console plain --max-workers=2`: 취소 직전·정확한 시작·시작 후·취소 반복 및 필수 시각 4건 성공, 실패·오류·건너뜀 0.
- 실제 예약 API·소유권·DB 잠금·생성과의 경쟁·브라우저는 위 단독 검사에 포함하지 않는다. PR #21 및 후속 통합 후 실행해야 한다.

- 2026-12-18 06:21~06:22 UTC, 같은 제품 트리에서 `./gradlew clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL을 포함한 전체 서버 127건 성공, 실패·오류·건너뜀 0. 문서/API 검사와 PR 경로 규칙 7건 성공. 이것은 A08 API나 생성·취소 경합을 검증한 결과가 아니다.

- 2026-12-18 07:25 UTC, PR #17 병합 dev `7da841ac8f8432a4e550fb2c81180a128f77f1ec`를 개인 브랜치에 임시 통합한 제품 트리 `7e16e77f15a194d8c66d53d39eb2e348eabc7539`에서 전체 `clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 167건 성공, 실패·오류·건너뜀 0. 문서/API 검사 및 PR 경로 규칙 7건 성공. 실제 A08 API·예약 경합은 미구현이다.

- 2026-12-20 03:24~03:25 UTC, A05 공개 가용성 화면 PR #19 병합 dev `effc8ce00c88560a1ae53ed020c56aea29d5346d`를 임시 통합한 제품 트리 `bee8f0ff31bdc746c4609e6e8f7e6f841a3d5444`에서 전체 `clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 186건 성공, 실패·오류·건너뜀 0. 문서/API 검사 및 PR 경로 규칙 7건 성공. A08 실제 조회·취소 API와 예약 생성/취소 경합은 아직 미구현이다.

## 본인 예약 조회·취소 API 기반 — 2026-12-21 UTC

- 기준 dev `effc8ce00c88560a1ae53ed020c56aea29d5346d` 및 개인 head `b8b545c1837cd99d9d68939575b1bb2c8713e111` 위 미커밋 제품 작업 트리, Linux ARM64 / Java21. 새 Entity·스키마는 추가하지 않았다.
- 실제 PostgreSQL·HTTP·세션으로 비로그인 차단, 본인 목록·상세·정렬·필터·빈 페이지, 비활성 룸·큰 ID, 타인과 없는 예약 동일404, ADMIN의 타인 조회·취소 거절, CSRF 없는 취소 거절, 시작 후409, 반복 취소204와 DB 취소 기록을 확인했다.
- 별도 PostgreSQL 연결이 룸 행을 잠그고 HTTP 취소 트랜잭션의 Lock 대기를 확인한 뒤 시작 시각을 과거로 변경·커밋했다. 취소 요청은 잠금 획득 후 최신 상태/시각을 재검증해409이며 DB는 ACTIVE를 유지했다. 별도 잠금 시간초과는503·데이터 불변으로 확인했다. 이는 실제 A07 예약 생성 API와의 경합을 대신하지 않는다.
- `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 193건 성공, 실패·오류·건너뜀0. 새 HTTP 테스트 7건과 기존 시간 판단 4건을 포함한다.
- 최초 대상 테스트는 테스트 코드의 AssertJ 메서드 이름 오류로 컴파일 실패했다. 수정 후 대상 테스트를 실행했고 전체 재실행에 성공했다. 문서/API 검사 및 PR 경로 규칙 7건 통과.
- 화면·캐시 연계, 실제 PR #21 생성 HTTP와의 동시성, A10 운영 제한 API와의 경쟁 및 해당 전체 브라우저 E2E는 미구현 또는 미실행이다.

## 본인 예약 화면 연결 — 2026-12-21 UTC

- 기준: dev `effc8ce00c88560a1ae53ed020c56aea29d5346d`, A08 API head `f7fe491080cd7342b84d1bc1a07642ce29a61812` 위 화면 변경 작업 트리, Linux ARM64 / Node 24. 기존과 동일한 잠금 파일을 확인한 로컬 의존성을 사용했다.
- `npm test`: 개발 서버 검사 4건, Vitest 42건 성공. 목록·상세·취소·CSRF, 세션 전환·만료, 회원 불일치 응답 차단을 포함한다. `npm run typecheck`, `npm run lint`, `npm run build` 성공.
- `python3 backend/scripts/verify_auth_e2e.py`: 격리된 실제 PostgreSQL·백엔드·Jupyter 경로 프론트엔드와 Playwright Chromium으로 데스크톱·모바일 포함 11건 성공. 가입 후 테스트용 예약을 DB에 준비해 로그인·내 예약 상세·취소·DB 상태를 확인했다. 실제 예약 생성 API를 사용한 E2E는 아니다.
- 최초 TypeScript 검사는 테스트에 세션 응답 필수 시각이 빠져 실패했고 테스트 데이터를 수정한 후 재검사에 통과했다. 이전 계정의 캐시가 세션 확인 전에 노출되는 회귀 테스트는 수정 전 실패를 확인하고 수정 후 통과했다.
- A07 PR #21의 실제 예약 생성과 A08 취소의 경쟁, A10 제한 API와의 경쟁, 공통 라우터를 변경하는 A06 PR #30과의 통합 검증은 남았다.

## A07·A08 임시 통합 검증 — 2026-12-21 UTC

- 기준: A08 `5833156363da675bd99c014917cb5b404f44b567`, A07 `5764aba3be8ca4df2169533f19823d040d510308`. 두 PR은 모두 미병합이며, 별도 로컬 worktree에서만 임시 병합했다. 협업 이력 충돌은 양쪽 기록을 보존하고 Playwright 모바일 목록에 양쪽 테스트를 포함했다. 이 검증을 실제 dev 병합이나 승인으로 해석하지 않는다.
- 실제 PostgreSQL의 별도 연결로 룸 행을 잠근 뒤 실제 HTTP 예약 취소와 생성이 모두 잠금을 기다리는 것을 확인했다. 취소가 먼저 처리되는 경우 생성 201·기존 예약 CANCELLED·신규 예약 ACTIVE, 생성이 먼저 처리되는 경우 생성 409·취소 204·활성 예약 0건을 확인하고 소유자 및 활성 예약 중복이 없는 DB 상태를 검사했다. `./backend/gradlew -p backend test --tests 'com.studyroom.reservation.create.ReservationCreateApiTest.cancellationAndCreationSerializeThroughTheSameRoomLock' --no-daemon --console plain --max-workers=2`: 2건 성공.
- 같은 임시 통합 트리에서 `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain --max-workers=2`: 240건 성공, 실패·오류·건너뜀 0. 종료 시 일부 테스트 커넥션 풀 종료 대기 경고가 발생했으나 명령은 성공했다. 프론트엔드 `npm test`는 개발 서버 4건과 Vitest 56건 성공, 타입 검사·린트·프로덕션 빌드 성공.
- `python3 backend/scripts/verify_auth_e2e.py`: 격리 PostgreSQL 및 실제 서버·Jupyter 경로에서 Chromium 13건 성공. 데스크톱과 모바일에서 실제 예약 생성→중복 거절→내 예약 취소→가용 시간 복구를 확인했다. 최종 DB에서 서로 다른 회원의 취소 예약 2건과 각각의 취소자·취소 시각을 확인했다.
- 첫 E2E 실행은 브라우저 13건이 통과했으나 기존 실행기가 활성 예약 2건을 기대해 최종 DB 검사에서 실패했다. 임시 통합 트리에서 취소된 예약 2건을 검증하도록 조정한 뒤 전체 명령을 재실행해 통과했다. 초기 실행 준비 과정에서 잘못된 작업 경로와 bootJar 누락도 수정했다.
- 위 추가 경합·E2E 테스트 및 실행기 조정은 임시 worktree에서만 실행되었다. PR #31이나 #21에 포함되지 않으며 선행 PR 병합 후 공통 파일·테스트에 반영하고 다시 검증해야 한다. A10 제한 시간과의 실제 API 경합, A06 PR #30과의 최종 통합은 아직 검증하지 않았다.
