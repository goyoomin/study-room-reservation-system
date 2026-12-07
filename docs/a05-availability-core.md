# A05-1 예약 가능 시간 계산 코어

송원진 담당 A05의 첫 단계다. 이번 변경은 시간 계산 도메인과 테스트를 추가한다.
A04 PR#8 공통 정책/룸 조회 및 A03 PR#10 인증은 별도 검토 중이다. A05 전체 완료나 공개 API·화면 연결 완료로 표시하지 않는다.
현재 기준은 dev5109f7d이며 미병합 PR의 코드를 가져오지 않는다.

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

하루 슬롯 수를 S, 활성 예약·제한 구간 수를 N이라 하면 계산량은 O(S×N)이다.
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

위 값은 예시다. A04 병합 후 실제 adapter는 공통 BookingPolicy와 Clock을 주입하고 다음처럼 변환한다.

```java
var schedule = new AvailabilityCalculator.Schedule(
        ZoneId.of(bookingPolicy.timezone()), LocalTime.parse(bookingPolicy.businessOpen()),
        LocalTime.parse(bookingPolicy.businessClose()), bookingPolicy.slotMinutes(),
        bookingPolicy.bookingWindowDays());
```

## 후속 연결 책임

- 룸의 ACTIVE 확인, 비활성/없는 룸404 ROOM_NOT_FOUND.
- 필수 date 형식 오류400 VALIDATION_ERROR, 날짜 범위 예외400 INVALID_RESERVATION_TIME 매핑.
- 서울 날짜를 UTC 조회 구간으로 변환하고 해당 룸의 ACTIVE reservations/closures만 읽는다.
  조회 조건은 `start_at < 조회끝 AND end_at > 조회시작`이다. CANCELLED/RELEASED를 제외한다.
  다른 룸에서의 본인 예약을 공개 가용성에서 제외하지 않는다.
- API `/api/v1/rooms/{roomId}/availability?date=YYYY-MM-DD`의 문자열 roomId/date/bookingPolicy/serverNow/slots 조립.
- 기존 룸 상세에 날짜/슬롯 선택을 연결하고 서버 정책/시각을 사용한다. 예약·취소·제한 변경 후 캐시를 갱신한다.
- 공개 GET 보안 규칙, 실제 PostgreSQL API·브라우저 검증과 A03/A04 통합 회귀.

현재 코어는 DB 상태를 입력받지 않으므로 취소/해제 제외를 구현했다고 주장하지 않는다.
최소/최대 예약 길이와 연속 슬롯 선택은 이후 API/화면·예약 생성의 책임이며 슬롯 자체를 최대3시간 묶음으로 만들지 않는다.
A07 공통 잠금 계약을 대신하거나 예약 성공을 보장하지 않는다.

## 검증

```sh
./backend/gradlew -p backend clean test bootJar --no-daemon --console plain
python3 scripts/validate_docs.py
python3 -m unittest discover -s scripts/tests -q
```

[실제 검증 결과](test-results/a05-availability-core.md)를 확인한다.
