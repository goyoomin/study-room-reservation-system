# A07-1 공통 룸 잠금 검증

- 담당: 송원진. 상대 검토·승인·병합은 대기 상태다.
- 실행 시각: 2026-12-08T16:21:22Z (UTC)
- 기준: `dev`의 `5109f7d6ff8e71aec4f0427b1470958c924dfbac`에서 분기한 `wonjin/feature-a07-room-write-lock`.
- 환경: Linux ARM64, Java Temurin 21.0.13.1+2, Gradle 9.9.3, Spring Boot 4.1.3,
  전용 Rootless Docker 29.6.2, 실제 PostgreSQL 17.12 Testcontainers.
- PostgreSQL 이미지 digest: `sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9`.

## 검증 방법과 결과

`DOCKER_HOST=unix:///run/studyroom-docker/docker.sock`,
`TESTCONTAINERS_HOST_OVERRIDE=127.0.0.1`,
`TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/run/netsec-studyroom-wonjin/api/docker.sock`를 적용했다.
테스트는 격리된 임시 DB와 가상 룸만 사용한다. 기존 개발 DB와 실행 중인 서버는 변경하지 않았다.

| 요구사항 | 실제 검증 | 결과 |
|---|---|---|
| 기존 기능 회귀 | 변경 전 `clean test bootJar` | PASS, 기존 44개 |
| 전체 회귀·JAR | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | PASS, 57개, 실패·오류·skip 0 |
| 외부 쓰기 트랜잭션 필수 | 무트랜잭션·읽기 전용 호출 거절 | PASS |
| 최신 룸 상태·정원 | 비활성 룸 유지보수 허용·없는 룸 구분 | PASS |
| 같은 룸 직렬 처리 | 별도 스레드·DB 연결·트랜잭션, `pg_blocking_pids`로 실제 대기 관찰 | PASS |
| 호출자 커밋까지 잠금 유지 | 잠금 함수 반환 후 변경·대기, 커밋 후 대기자의 최신 상태 확인 | PASS |
| 다른 룸 병렬 처리 | 첫 룸을 잡은 채 두 번째 룸 잠금 성공 | PASS |
| 롤백·잠금 해제 | 룸 변경 후 의도적 예외, 원래 정원과 후속 잠금 성공 확인 | PASS |
| 이전 JPA 조회값 갱신 | 별도 트랜잭션의 정원 4→9 변경 후 캐시 보유 호출자의 잠금 결과 9 | PASS |
| 실제 잠금 시간초과 | 한 연결이 잠근 상태에서 다른 연결 요청, SQLSTATE `55P03`, 이후 재잠금 | PASS |
| 실제 데드락 | 서로 다른 두 행을 역순 잠금, 1건 성공·1건 `40P01`, 피해 트랜잭션만 롤백 | PASS |
| 짧은 기존 제한 보존 | 기존 50ms 설정 유지 | PASS |
| 연결 풀 설정 누출 방지 | 커밋·롤백 각각 후 풀의 실제 동일 PID 연결에서 timeout=0 복원 | PASS |

추가 잠금 테스트는 `RoomWriteLockTest`의 13개다. H2·mock·순차 요청으로 대체하지 않았다.
동시 실행은 latch로 제어하고, 단순 시간 지연만으로 DB 경합을 판정하지 않았다.
의도적인 데드락은 오류 전파를 검증하기 위한 테스트이며 실제 여러 룸의 잠금 순서는 ID 오름차순이다.

## RED에서 GREEN으로 확인한 내용

1. 새 잠금 계약이 없는 상태에서 테스트를 먼저 실행해 타입·읽기 접근자 부재로 컴파일 실패했다.
2. 최소 잠금 구현 후 13개 중 11개가 성공했다. 두 실패 중 읽기 전용 오류는
   `@Repository`의 Spring 예외 변환을 반영해 기대 타입을 보완했다.
3. 나머지 실패는 실제 결함이었다. 같은 영속성 컨텍스트에서 먼저 조회한 Room은
   `find(..., PESSIMISTIC_WRITE)` 이후에도 정원 9 대신 4를 반환했다.
   잠금 후 `refresh(..., PESSIMISTIC_WRITE)`를 추가해 해당 회귀와 13개 전체가 통과했다.
4. 이후 전체 기존 44개와 새 13개, JAR 빌드까지 다시 실행해 57개 성공을 확인했다.

기존 Gradle 10 예정 제거 경고와, DB 중단을 검증하는 기존 테스트의 연결 풀 종료 경고는 남아 있다.
이를 오류 없는 로그라고 기록하지 않는다. 테스트 실패·오류·skip은 0이다.

## 범위와 남은 검증

이 검증은 [잠금 계약](../room-locking.md)의 기반에 한정된다.
A07의 예약 생성 API·화면, A06/A08/A10의 실제 쓰기 경로 연결, HTTP 409/503 매핑,
10건 동시 예약과 예약/제한·취소·비활성화·정원 변경 간 기능 경합은 아직 미구현·미실행이다.
A03/A05의 미병합 코드는 이 브랜치에 복사하지 않았다.
스키마·의존성·프론트엔드 변경과 운영 DB 적용·배포는 수행하지 않았다.
공동 승인·필수 검사 설정·후속 기능의 수용 검증은 별도로 확인해야 한다.
