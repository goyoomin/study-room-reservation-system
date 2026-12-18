# A07-2 예약 시간 검증 코어

담당 송원진 / 고유민 검토 대기.
[요구사항 §5](requirements.md)와 [시간 테스트 BK01~BK04](test-plan.md)를 기준으로
예약 생성 전에 필요한 시간 검증만 구현한다. [실행 결과](test-results/a07-reservation-time.md).
공통 파일 영향과 분할 범위는 [이슈 #16](https://github.com/goyoomin/study-room-reservation-system/issues/16)에 기록했다.

## 입력과 결과

`reservation.create.ReservationTimeValidator.validate(startAt, endAt, serverNow, rules)`를 사용한다.
세 시각은 `Instant`이고 정상 입력은 반환값 없이 통과한다. 요청 시간 위반은
`InvalidReservationTime`으로 구분하며 입력값을 오류 메시지에 담지 않는다.
이 클래스는 Spring 빈·DB·HTTP에 의존하지 않는다.

`Rules`는 서버 공통 정책에서 다음 필드를 받아 만드는 불변 입력이다.

| 필드 | 자료형 | 의미 |
|---|---|---|
| timezone | ZoneId | 시설 기준 Asia/Seoul |
| businessOpen / businessClose | LocalTime | 당일 영업 시작·종료 |
| slotMinutes | int | 자정부터 계산한 분 단위 예약 경계 |
| minReservationMinutes / maxReservationMinutes | int | 예약 길이 범위, 양끝 포함 |
| bookingWindowDays | int | 서울 오늘을 포함한 예약 가능 날짜 수 |

제품 코드에는 기본 숫자 설정을 다시 두지 않는다. 현재 dev에 포함된 A04의 공통 `BookingPolicy`를
후속 예약 서비스 구성에서 한 번 변환해 전달한다. `Rules` 자체가 별도 환경설정이나 정책 저장소는 아니다.
이 PR에서는 별도의 기본 정책 빈·전역 Clock이나 A05 API/화면 구현을 추가하지 않는다. 최신 dev에서 병합된 A05 계산·점유 조회 코어는 그대로 상속한다.
잘못된 정책(빈 영업시간, 0 이하 단위·기간, 단위에 안 맞는 영업 경계·예약 길이 등)은 생성 시 거절한다.
설정·serverNow 누락은 프로그래밍 오류이며 요청 시간 오류와 구분한다.

## 검증 규칙

1. startAt/endAt이 있고 `startAt > serverNow`, `endAt > startAt`이어야 한다.
2. 두 시각을 서울로 변환했을 때 같은 날짜여야 한다.
3. 시작 날짜는 서울 오늘부터 `bookingWindowDays - 1`일 뒤까지다. UTC 날짜나 경과 24시간으로 세지 않는다.
4. 시작은 영업 시작 이상, 종료는 영업 종료 이하다.
5. 시작·종료 모두 초와 나노초가 0이고 `slotMinutes` 경계여야 한다. 자동 반올림·절삭하지 않는다.
6. 실제 경과 예약 길이는 최소 이상·최대 이하다.

기본 정책을 입력하면 09:00~09:30, 19:00~22:00, 오늘로부터 13일 뒤가 허용된다.
now와 같은 시작, 10:15 경계, 초·나노초가 있는 값, 3시간 초과, 자정 통과, 14일 뒤는 거절한다.
API에 표현된 오프셋이 달라도 같은 Instant면 같은 결과다. 입력의 원래 달력 날짜로 판단하지 않는다.
서울 날짜로 변환할 수 없는 극단적인 요청 시각도 같은 시간 오류로 처리한다.

## 후속 연결 계약

A03 인증·A04 룸 조회·공통 룸 잠금과 A05 계산·점유 조회 PR12는 최신 dev `c218ec97bd9d17610fe3bf64d0fa4a6bfff2ba94`에 반영되어 있다.
A05 API/화면 PR19는 선행 대기 조건을 해소해 고유민 리뷰 대기이며, PR19와 이 시간 코어 PR17의 승인·병합은 별도다. 이 선행 작업들의 공동 검토·병합 후 예약 생성 PR21에 연결한다.
`serverNow`는 클라이언트가 지정하지 않으며 서버의 주입된 Clock에서 얻는다.
요청의 형식 검증과 별개로, **룸 잠금을 얻은 뒤 최신 서버 시각으로 다시 검증**해야 한다.
잠금 대기 전에 얻어 둔 시각이나 가용성 조회 결과를 최종 판단에 재사용하지 않는다.

HTTP 연결에서는 `InvalidReservationTime`을 기존 [API 계약](api.yaml)의
400 `INVALID_RESERVATION_TIME`으로 변환한다. 이 단계에는 해당 컨트롤러·오류 매핑이 없다.
오프셋 없는 문자열·잘못된 JSON·알 수 없는 필드 거절 역시 HTTP 입력 경계의 후속 검증이다.
이 코어는 룸 상태·정원·신청 인원·예약/제한 중복을 판단하지 않는다.
예약과 제한의 `[start,end)` 겹침 검사, 실제 트랜잭션 저장, 예약 API의 인증·권한과 예약 화면/E2E도 후속 범위다.
최신 dev와 통합한 인증·공개 룸 조회의 브라우저 회귀는 별도로 실행하며, 예약 E2E 성공으로 계산하지 않는다.
단위 테스트 성공을 예약 생성 성공이나 전체 A07 완료로 기록하지 않는다.
