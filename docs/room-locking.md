# A07-1 공통 룸 쓰기 잠금

담당 송원진 / 고유민 검토 대기. 이 문서는 [공동 작업 계획](collaboration.md)의 A07 선행 공통부 구현 계약이다.
예약 생성 전체 기능이나 모든 쓰기 경로의 연결 완료를 뜻하지 않는다.
[무결성 설계](erd.md) · [테스트 계획](test-plan.md) · [실행 결과](test-results/a07-room-lock.md).

## 사용 계약

`room.locking.RoomWriteLock.lock(long roomId)`는 기존 **쓰기 트랜잭션**에 참여해
JPA `PESSIMISTIC_WRITE`로 해당 `rooms` 행을 잠근다. 반환값은 Entity 대신
불변 `LockedRoom(long id, Room.Status status, int capacity)`다.
이 내부 모델의 숫자 ID는 HTTP 응답 DTO가 아니다. API에 연결할 때는 기존 문자열 ID 계약을 적용한다.

호출 순서는 다음과 같다.

1. 인증·권한과 요청 형식을 검증한다.
2. 서비스의 `@Transactional(isolation = Isolation.READ_COMMITTED)` 쓰기 트랜잭션을 시작한다.
3. 주입받은 `RoomWriteLock` 빈의 `lock(roomId)`를 호출한다.
4. 반환된 최신 상태·정원을 검증하고 예약·제한 등 관련 데이터를 **잠금 이후 다시 조회**한다.
5. 도메인 검증, 저장, flush를 수행한다. 호출자 트랜잭션의 커밋 또는 롤백까지 잠금을 유지한다.

`MANDATORY`이므로 외부 트랜잭션이 없으면 실패한다. 이 함수 안에서 별도 트랜잭션을 열거나
`REQUIRES_NEW`로 잠금만 따로 끝내지 않는다. 읽기 전용 트랜잭션도 거절한다.
`@Repository`의 예외 변환에 따라 이 오용은 `InvalidDataAccessApiUsageException`
(원인 `IllegalStateException`)으로 전달된다. 요청의 정상적인 충돌로 처리할 오류가 아니다.

비활성 룸도 잠글 수 있다. 취소·제한 해제·재활성화가 필요하기 때문이다.
예약 생성과 신규 제한 등록 등의 기능은 잠금 획득 후 `ACTIVE` 여부를 별도로 검사한다.
존재하지 않는 룸은 `RoomLockNotFound`로 구분한다. HTTP 404 매핑은 해당 API를 연결할 때 구현한다.

호출자가 먼저 읽어둔 Room Entity가 있어도 잠금 후 `refresh`해 상태·정원을 다시 읽는다.
**Room 변경은 반드시 잠금 호출 이후에 수행한다.** 먼저 변경하면 refresh가 미저장 변경을 버릴 수 있다.
여러 룸을 잠글 기능이 생기면 모든 경로가 룸 ID 오름차순을 사용한다.
같은 룸은 직렬로 처리되고 서로 다른 룸에 전역 잠금을 걸지 않는다.

## 잠금 대기와 오류

설정 `studyroom.room-lock.timeout-ms`는 양수 밀리초이며 기본값은 3,000이다.
PostgreSQL `set_config(..., true)`로 현재 트랜잭션에만 `lock_timeout`을 설정한다.
0(무제한)이면 설정값을 사용하고, 이미 더 짧은 제한이 있으면 그 값을 유지한다.
커밋·롤백 뒤 동일한 실제 풀 연결에서 원래 값으로 복원되는 것을 검증했다.
트랜잭션의 남은 DB 작업에도 이 제한이 적용된다. 전체 요청이나 전체 트랜잭션의 총 시간 제한은 아니다.
각 잠금 획득 시도에 대한 제한이라는 점은 [PostgreSQL 17 설정 문서](https://www.postgresql.org/docs/17/runtime-config-client.html#GUC-LOCK-TIMEOUT)를 따른다.
트랜잭션 한정 설정은 [set_config 공식 설명](https://www.postgresql.org/docs/17/functions-admin.html#FUNCTIONS-ADMIN-SET)을 따른다.

실제 DB의 잠금 시간초과(SQLSTATE `55P03`)와 데드락(`40P01`)은 원인 예외를 보존해 전파한다.
여기서 일반 예약 충돌로 바꾸거나 무조건 재시도하지 않는다.
호출 서비스는 오류를 삼킨 뒤 같은 실패 트랜잭션으로 계속 작업하면 안 된다.
API 연결 시 기존 오류 정책에 따라 일시 장애는 안전한 503 응답으로, 배타 제약 위반은 409로 구분한다.
이 단계에는 해당 HTTP 매핑이 없고 SQL·스택 트레이스·제약 이름을 응답에 담는 기능도 추가하지 않았다.

## 공동 파일 영향과 후속 연결

[이슈 #14](https://github.com/goyoomin/study-room-reservation-system/issues/14)에 공통 파일 영향을 먼저 기록했다.
`Room`에는 `getId/getStatus/getCapacity` 읽기 접근자만 추가한다.
스키마, 적용된 Flyway, 의존성, 프론트엔드, 공통 보안 설정은 변경하지 않는다.
A04/A06에서 같은 접근자를 추가했다면 병합 시 각 메서드는 하나만 유지하고 양쪽 테스트를 실행한다.

| 후속 기능 | 잠금 후 수행할 검증·변경 |
|---|---|
| A07 예약 생성 | 룸 상태·정원·예약 시간·룸/회원 중복·제한 검증 후 저장 |
| A08 예약 취소 | 예약의 룸 ID를 식별한 후 룸 잠금, 예약 재조회·소유자/상태/시작 시각 검증 후 취소 |
| A06 룸 상태·정원 변경 | 룸 잠금, 최신 활성 예약을 재조회해 정원 감소 검증 후 변경 |
| A10 제한 등록·해제 | 룸 잠금, 대상 제한 재조회·상태/시간/기존 예약·제한 검증 후 변경 |

예약과 제한 사이의 중복 방지는 모든 쓰기 진입점이 같은 룸 잠금을 준수해야 성립한다.
이 기반만 추가했다고 두 테이블의 동시성이나 전체 예약 서비스가 완성된 것은 아니다.
동일 회원의 서로 다른 룸 예약은 룸 잠금만으로 막을 수 없으며 기존 DB 배타 제약과 기능 검증이 필요하다.
운영자 감사 로그, HTTP 응답 및 실제 동시 예약·취소·제한 경합 수용 테스트는 후속 기능에서 연결한다.
