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
