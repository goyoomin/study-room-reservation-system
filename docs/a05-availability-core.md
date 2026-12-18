# A05 가용성 서버 기반 — 시간 계산과 활성 점유 조회

송원진 담당 A05의 계산 코어(A05-1)와 활성 예약·제한 DB 조회(A05-2)를 구현한다.
A03 PR #10까지 병합된 dev `8b150161baba71f557f98ef6266716d62c2a6508`을 반영했다(2026-12-16 UTC).
회원·인증 및 기존 룸·공통 잠금 코드는 dev의 병합 결과를 그대로 상속한다. 가용성 계산·조회 제품 코드는 변경하지 않았다.
이 PR은 계산·조회 기반 범위이며, 공개 API·화면 연결은 별도 초안 PR #19에서 검증한다. A05 전체 완료로 표시하지 않는다.

## 입력과 출력

`AvailabilityCalculator.calculate(date, serverNow, schedule, activeReservations, activeClosures)`는
가용한 `TimeRange(startAt, endAt)`의 정렬된 불변 목록을 반환한다.

- `date`: 예약일 LocalDate.
- `serverNow`: 서버가 같은 요청에서 한 번 취득한 Instant. 계산기가 시스템 시계를 다시 읽지 않는다.
- `schedule`: 공통 서버 설정에서 전달할 시간대·영업 시작/종료·단위(분)·예약 가능 날짜 수.
- 나머지 두 목록: 해당 룸의 **활성** 예약/제한 시간 구간. 회원/룸/예약 ID나 개인정보를 포함하지 않는다.

Schedule은 입력 값 객체다. Spring 설정 bean이나 기본 운영 정책을 새로 만들지 않는다.
서비스 기본 09~22시·30분·14개 날짜를 계산기 안에 하드코딩하지 않고 호출자 값으로 처리한다.
시간대는 합의된 Asia/Seoul만 허용하며 같은 날짜 안의 영업 구간과 단위 경계를 검증한다.

## 계산 규칙

1. serverNow의 서울 날짜부터 `bookingWindowDays`개 날짜만 허용한다. 범위 밖은 `AvailabilityDateOutOfRange`다.
2. 영업 시작부터 단위 길이로 슬롯을 생성한다. 종료는 영업 종료를 넘지 않는다.
3. 슬롯 시작이 serverNow보다 엄격히 미래여야 한다. 같은 시각은 제외하며 초/나노초를 버리지 않는다.
4. 예약 또는 제한과 `slot.startAt < occupied.endAt && slot.endAt > occupied.startAt`이면 제외한다.
5. 인접한 [start,end) 경계는 허용한다. 여러 날짜 제한·중복·순서·부분 겹침은 같은 기준으로 계산한다.

하루 슬롯 수를 S, 활성 예약·제한 구간 수를 N이라 하면 계산량은 O(S×(N+1))이다.
기본 정책은26개 슬롯이며 범위 병합/별도 슬롯 테이블/캐시를 도입하지 않는다.
조회는 안내다. 이후 예약 생성은 최신 DB 상태와 공통 ROOM 잠금으로 다시 검증해야 한다.

## 사용 예시

```java
var schedule = new AvailabilityCalculator.Schedule(
        ZoneId.of("Asia/Seoul"), LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 14);
var result = new AvailabilityCalculator().calculate(
        LocalDate.of(2026, 12, 7), Instant.parse("2026-12-06T23:00:00Z"), schedule,
        List.of(new TimeRange(Instant.parse("2026-12-07T01:00:00Z"),
                              Instant.parse("2026-12-07T02:00:00Z"))), List.of());
// 서울08시에 계산, 서울10~11시 점유 제외: 26개 중24개 슬롯.
```

위 값은 예시다. 후속 공개 API adapter는 공통 BookingPolicy와 Clock을 주입하고 다음처럼 변환한다.

```java
var schedule = new AvailabilityCalculator.Schedule(
        ZoneId.of(bookingPolicy.timezone()), LocalTime.parse(bookingPolicy.businessOpen()),
        LocalTime.parse(bookingPolicy.businessClose()), bookingPolicy.slotMinutes(),
        bookingPolicy.bookingWindowDays());
```

## 실제 PostgreSQL 점유 조회 (A05-2)

`AvailabilityQueryRepository.findActiveRoomOccupancy(roomId, window)`는 읽기 전용 트랜잭션으로
ACTIVE 룸의 존재를 확인하고, 같은 룸의 활성 예약과 제한 중 조회 구간과 겹치는 시간만 읽는다.
예약/제한 SQL은 고정 문자열이며 roomId와 UTC OffsetDateTime을 파라미터로 바인딩한다.
`start_at < window.endAt AND end_at > window.startAt`이므로 시작일이 다른 여러날 제한도 포함한다.
경계만 맞닿으면 제외하고, 포함한 행의 시간 범위는 원래 값 그대로 전달한다.

- `Optional.empty()`: 없는 룸과 INACTIVE 룸. 기존 예약/제한을 삭제하지 않는다.
- 값이 있는 빈 `Snapshot`: 활성 룸이지만 해당 구간 점유가 없다. 아직 영업/now 규칙은 계산해야 한다.
- `Snapshot.reservations()/closures()`: ACTIVE만 선택한 정렬·불변 TimeRange 목록.
  CANCELLED/RELEASED/다른 룸을 제외하며 회원별로 결과를 바꾸지 않는다.
- 결과에는 이름·이메일·비밀번호·사유·예약/회원 ID·Entity가 없다. Snapshot은 내부 결과이며 공개 응답은 계산된 슬롯이다.
- DB 장애의 DataAccessException/TransactionException을 빈 목록으로 바꾸지 않는다. HTTP 연결 단계에서503으로 변환한다.

현재 기본 READ COMMITTED에서는 세 SELECT가 완전히 같은 시점의 상태를 보장하지 않는다.
조회 도중 운영 상태/점유가 바뀔 수 있으며, 결과는 안내다. 쓰기 잠금과 예약 성공 보장으로 해석하지 않는다.

A04 공통 정책·Clock과 연결할 서비스에서는 입력 날짜/예약 가능 기간을 먼저 검증하고 다음 흐름을 사용한다.

```java
var dayWindow = new TimeRange(date.atStartOfDay(schedule.timezone()).toInstant(),
        date.plusDays(1).atStartOfDay(schedule.timezone()).toInstant());
var occupancy = repository.findActiveRoomOccupancy(roomId, dayWindow);
var slots = occupancy.map(value -> calculator.calculate(date, serverNow, schedule,
        value.reservations(), value.closures()));
// empty는 이후 HTTP404로 매핑한다. Snapshot 자체를 API 응답으로 반환하지 않는다.
```

DB 저장 시각의 정밀도는 마이크로초이며 조회 바인딩/복원에서 오프셋을 명시한다.
[PostgreSQL17 날짜/시간 자료형](https://www.postgresql.org/docs/17/datatype-datetime.html)의 해상도를 기준으로 한다.
일반 TimeRange의 나노초 경계가 반올림되어 실제 교집합을 놓치지 않도록 조회 시작은 마이크로초 내림,
종료는 올림으로 바인딩한다. 저장된 값은 마이크로초 격자이므로 정확한 [start,end) 교집합을 유지한다.
실제 API의 조회 범위는 서울 날짜의 자정 경계로 만들어 전달할 예정이다.

## 후속 연결 책임

- 조회 결과의 empty를 비활성/없는 룸404 ROOM_NOT_FOUND로 매핑.
- 필수 date 형식 오류400 VALIDATION_ERROR, 날짜 범위 예외400 INVALID_RESERVATION_TIME 매핑.
- 검증된 서울 날짜의 UTC 조회 구간으로 현재 Repository를 호출하고, 공통 BookingPolicy/Clock과 계산기를 연결한다.
- API `/api/v1/rooms/{roomId}/availability?date=YYYY-MM-DD`의 문자열 roomId/date/bookingPolicy/serverNow/slots 조립.
- 기존 룸 상세에 날짜/슬롯 선택을 연결하고 서버 정책/시각을 사용한다. 예약·취소·제한 변경 후 캐시를 갱신한다.
- 공개 GET 보안 규칙, 실제 PostgreSQL API·브라우저 검증과 A03/A04 통합 회귀.

현재 DB 조회에서는 취소/해제를 제외하며 통합 테스트에서 상태 변경 후 슬롯 회복을 확인한다.
실제 취소/해제 API의 인증·권한·잠금·캐시 갱신까지 구현한 것은 아니다.
최소/최대 예약 길이와 연속 슬롯 선택은 이후 API/화면·예약 생성의 책임이며 슬롯 자체를 최대3시간 묶음으로 만들지 않는다.
A07 공통 잠금 계약을 대신하거나 예약 성공을 보장하지 않는다.

## 검증

```sh
./backend/gradlew -p backend clean test bootJar --no-daemon --console plain
python3 scripts/validate_docs.py
python3 -m unittest discover -s scripts/tests -q
```

[실제 검증 결과](test-results/a05-availability-core.md)를 확인한다.
