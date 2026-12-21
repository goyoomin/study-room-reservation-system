# A08 본인 예약 조회·취소 API 초안

로그인한 이용자의 예약 목록·상세와 취소 API를 준비한다. 기존 세션의 회원 ID를 사용하며 요청자가 회원 ID를 지정할 수 없다. ADMIN도 타인의 예약을 조회하거나 취소하지 못한다.

- `GET /api/v1/reservations/me`: 본인 목록, 선택 `status=ACTIVE|CANCELLED`, 페이지 0부터 기본 20·최대 100. 시작 시간 내림차순, 같은 시간은 ID 내림차순. 전체 건수와 페이지는 같은 SQL 스냅샷에서 계산한다.
- `GET /api/v1/reservations/{reservationId}`: 본인 상세. 다른 사람의 예약과 존재하지 않는 예약은 동일 404 `RESERVATION_NOT_FOUND`. 비활성 룸도 보존하며 현재 룸 이름을 제공한다.
- `DELETE /api/v1/reservations/{reservationId}`: CSRF·본인 확인 후 룸 행 잠금 → 예약 재조회 → 잠금 획득 후 서버 시각 판단. 이미 취소됐으면 204, ACTIVE가 시작됐으면 409 `RESERVATION_ALREADY_STARTED`, 시작 전 취소는 상태·취소자·취소 시각을 기록하고 204 본문 없이 응답한다.
- 식별자는 문자열, 시간은 오프셋을 가진 UTC ISO 8601이다. 성공 및 오류 응답은 no-store다. 잠금 타임아웃 등 일시적 데이터베이스 오류는 503이며 내부 SQL이나 제약명을 노출하지 않는다.

기존 스키마와 `RoomWriteLock`을 사용하고 새로운 예약 Entity나 생성 DTO를 도입하지 않는다. 본인 응답 형태는 `docs/api.yaml`의 Reservation 계약을 따른다. 생성 API PR #21이 통합되면 공통 응답 모델·라우팅·실제 생성/취소 경쟁 및 실패 시 롤백을 다시 검증해야 한다.

이 단계는 서버 API 기반이다. 내 예약 화면·인증 전환에 따른 화면 캐시 정리·예약 생성과 결합한 E2E·A10 제한 등록과의 실제 API 경합은 구현 또는 검증 완료가 아니다.
