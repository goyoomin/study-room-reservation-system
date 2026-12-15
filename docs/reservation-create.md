# A07 예약 생성과 중복 방지

담당 송원진, 검토 고유민. [이슈 #20](https://github.com/goyoomin/study-room-reservation-system/issues/20)의 A07-3 구현 범위다.
개인 통합 브랜치에 PR #10/#12/#17/#19를 반영하며 선행 승인·dev 병합 완료를 뜻하지 않는다.

## API·데이터 계약

`POST /api/v1/reservations`는 로그인한 USER/ADMIN과 유효한 CSRF 토큰이 필요하다.
요청은 roomId(양의 BIGINT 문자열), startAt/endAt(오프셋 포함 ISO8601), attendeeCount(정수1~100) 네 필드뿐이다.
클라이언트가 memberId·status를 지정하거나 숫자 roomId·문자열 인원·오프셋 없는 시간을 보내면400이다.
실제 인원은 현재 룸 정원 이하여야 하며 초과는409다. ADMIN 개인 예약도 같은 정책을 적용한다.

성공은 트랜잭션 commit 이후201과 [Reservation DTO](api.yaml)를 반환한다. Entity는 직접 반환하지 않는다.
id/memberId/roomId/cancelledBy는 문자열 식별자이며 현재 룸 이름·시작/종료·인원·ACTIVE·생성/수정 시각과
null cancelledAt/cancelledBy를 포함한다. 회원 이름·이메일·암호·세션은 포함하지 않는다. 응답은 no-store다.

## 쓰기 트랜잭션과 잠금 순서

1. 보안 필터에서 인증·권한/CSRF, Controller에서 요청 타입·필드·시간 형식을 검증한다.
2. 서비스의 쓰기 트랜잭션에서 기존 `RoomWriteLock.lock(roomId)`를 최초 한 번 호출한다.
3. 해당 회원 행을 `SELECT ... FOR UPDATE`로 잠근다. 순서는 항상 룸→회원이며 회원→룸으로 바꾸지 않는다.
4. 두 잠금을 얻은 뒤 주입된 Clock의 현재 시각을 읽고 공통 BookingPolicy의 시간 규칙을 검증한다.
5. 최신 룸 상태·정원, 룸의 ACTIVE 예약/제한, 본인의 ACTIVE 예약과의 [start,end) 겹침을 재조회한다.
6. 예약을 JPA로 저장·flush해 DB 제약을 검증하고 commit한다. 프록시 바깥 Controller가 그 후201을 만든다.

회원 잠금은 서로 다른 룸의 동일 회원 요청을 직렬화해 중복 요청이 정상적인 회원409로 끝나도록 한다.
서로 다른 회원·룸 사이의 전역 잠금은 없다. PostgreSQL의 룸/회원 배타 제약도 최종 방어로 유지한다.
관리 명령은 회원을 잠근 뒤 룸을 추가로 잠그지 않으므로 룸 잠금과 역순을 만들지 않는다.

가용성 조회는 안내이며 결과를 생성 검증에 재사용하지 않는다. 예약/제한은 별도 테이블이므로 모든 관련 쓰기가
같은 룸 잠금 규약을 따라야 한다. 취소·제한 해제·정원/상태 변경의 실제 API는 각 담당 작업에서 연결한다.

## A08 공통 모델과 후속 작업

`reservation.Reservation.book(...)`은 검증된 생성 입력과 서버 시각을 받아 ACTIVE Entity를 만든다.
`ReservationRepository`는 JPA 저장/조회, `ReservationResponse.from(entity, currentRoomName)`은 공통 응답 매핑이다.
Entity의 읽기 접근자를 추가하지만 취소·수정 메서드나 타인 예약 접근 기능은 이 작업에서 만들지 않는다.
A08은 본인 소유권을 검증하고 룸을 먼저 잠근 뒤 Entity를 재조회해 취소 상태를 변경해야 한다.
cancelledAt/cancelledBy/updatedAt과 반복 취소204는 A08이 구현한다. 담당은 고유민으로 유지한다.

## 오류와 검증 경계

입력/형식400 VALIDATION_ERROR, 시간400 INVALID_RESERVATION_TIME, 없는 룸404 ROOM_NOT_FOUND,
비활성409 ROOM_INACTIVE, 정원409 ROOM_CAPACITY_EXCEEDED, 룸예약·제한409 RESERVATION_CONFLICT,
회원겹침409 MEMBER_RESERVATION_CONFLICT를 구분한다.
DB 배타 제약 위반은 SQLSTATE23P01과 허용된 내부 제약 이름으로 구별하며 내부 이름은 응답에 노출하지 않는다.
실제23P01에서 Hibernate의 제약 이름 추출이 비어 있어 기존 PostgreSQL42.7.14 드라이버의 구조화 오류 메타데이터를 사용한다.
드라이버는 같은 고정 버전으로 컴파일에도 노출하고 lock의 구성 범위만 갱신한다. SQL 메시지나 상세 행 값은 파싱하지 않는다.
잠금 timeout/데드락/일시 연결 실패는503 SERVICE_TEMPORARILY_UNAVAILABLE, 예상하지 못한 오류는500이다.
실패한 트랜잭션 안에서 다시 조회하거나201을 먼저 보내지 않는다. 자동 무한 재시도는 없다.

예약 POST 응답이 유실되면 서버의 commit 여부를 화면만으로 알 수 없다. 자동 재전송하지 않고
예약 내역 확인 안내를 제공한다. 멱등 키는 기존 MVP 범위 밖이다. 내 예약 실제 조회·취소 화면은 A08에 속한다.

## 신청·결과 화면

룸 상세에서 시작 시간을 선택하면 서버 정책으로 연속 가능한 종료 시간만 제공한다.
최소/최대 길이·슬롯 단위·정원은 서버 응답을 사용하고, 비로그인 이용자에게는 로그인 경로를 안내한다.
신청 중에는 입력·날짜·슬롯 변경과 중복 클릭을 막고 새 CSRF 토큰으로 POST를 한 번 전송한다.
201의 본인 회원/룸·문자열 ID·요청 구간·인원이 일치해야 확정 결과를 표시한다.
확정 결과는 날짜 정책 갱신에도 유지하며 로그아웃·계정 또는 룸 변경 때 이전 결과를 폐기한다.
같은 슬롯을 재조회하는 동안 종료 시간·인원은 유지하고 신청은 막는다. 이미 확정된 결과는 룸 재조회 실패에도 보존한다.

성공과409 뒤 `['availability', roomId]`, `['room', roomId]`를 갱신한다. 후속 예약 조회의 캐시 접두사는
`['reservations']`, `['admin','reservations']`로 무효화하며 A08/A09 연결 시 같은 키 계약을 검토한다.
401은 세션 재조회 후 로그인 안내로 전환한다. POST 네트워크 오류·503·형식이 잘못된 성공 응답 등
commit 여부가 불분명하면 자동 재전송·완료 표시를 하지 않고 운영자에게 결과 확인을 요청하도록 안내한다.
아직 구현하지 않은 내 예약·취소 경로로 연결하는 링크는 제공하지 않는다.

실제 명령·환경·SHA·실패와 결과는 [검증 기록](test-results/a07-reservation-create.md)에 남긴다. 단위 시간 검증과 전체 A07·A11의
실제 운영 API 경합 검증은 구분하며 운영 배포·공동 승인 완료를 주장하지 않는다.
