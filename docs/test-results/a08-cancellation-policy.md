# A08 취소 판단 로컬 검증

- 기준: 2026-12-18 UTC, dev `c218ec97bd9d17610fe3bf64d0fa4a6bfff2ba94` 위 변경된 개인 작업 트리. Linux ARM64 / Java 21.
- `./backend/gradlew -p backend test --tests 'com.studyroom.reservation.cancel.CancellationPolicyTest' --no-daemon --console plain --max-workers=2`: 취소 직전·정확한 시작·시작 후·취소 반복 및 필수 시각 4건 성공, 실패·오류·건너뜀 0.
- 실제 예약 API·소유권·DB 잠금·생성과의 경쟁·브라우저는 위 단독 검사에 포함하지 않는다. PR #21 및 후속 통합 후 실행해야 한다.

- 2026-12-18 06:21~06:22 UTC, 같은 제품 트리에서 `./gradlew clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL을 포함한 전체 서버 127건 성공, 실패·오류·건너뜀 0. 문서/API 검사와 PR 경로 규칙 7건 성공. 이것은 A08 API나 생성·취소 경합을 검증한 결과가 아니다.

- 2026-12-18 07:25 UTC, PR #17 병합 dev `7da841ac8f8432a4e550fb2c81180a128f77f1ec`를 개인 브랜치에 임시 통합한 제품 트리 `7e16e77f15a194d8c66d53d39eb2e348eabc7539`에서 전체 `clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 167건 성공, 실패·오류·건너뜀 0. 문서/API 검사 및 PR 경로 규칙 7건 성공. 실제 A08 API·예약 경합은 미구현이다.

- 2026-12-20 03:24~03:25 UTC, A05 공개 가용성 화면 PR #19 병합 dev `effc8ce00c88560a1ae53ed020c56aea29d5346d`를 임시 통합한 제품 트리 `bee8f0ff31bdc746c4609e6e8f7e6f841a3d5444`에서 전체 `clean test bootJar --no-daemon --console plain --max-workers=2`: 실제 PostgreSQL 포함 186건 성공, 실패·오류·건너뜀 0. 문서/API 검사 및 PR 경로 규칙 7건 성공. A08 실제 조회·취소 API와 예약 생성/취소 경합은 아직 미구현이다.
