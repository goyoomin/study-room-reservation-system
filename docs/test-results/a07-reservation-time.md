# A07-2 예약 시간 검증 결과

- 담당: 송원진. 고유민 검토·승인 및 dev 병합 대기.
- 실행 완료 시각 UTC: 2026-12-14T06:51:57Z.
- 브랜치: `wonjin/feature-a07-reservation-time-policy`, 분기 기준 `5109f7d6ff8e71aec4f0427b1470958c924dfbac`.
- 검증한 구현 SHA: `c042f904693f6222bdbab4eacc07071c3e4e5ede`.
  커밋 후 같은 전체 명령을 다시 실행해 21초 성공을 확인했다(확인 시각 UTC: 2026-12-14T06:54:08Z).
- 환경: Linux ARM64, Java Temurin 21.0.13.1+2, Gradle Wrapper 9.9.3, Spring Boot 4.1.3,
  전용 Rootless Docker 29.6.2, PostgreSQL 17.12 Testcontainers.
- PostgreSQL digest: `sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9`.

## 명령과 실제 결과

| 요구사항 | 실행 | 결과 |
|---|---|---|
| 기존 기준 확인 | 변경 전 `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | PASS, 44개 |
| 테스트 우선 | 시간 검증 테스트 작성 후 같은 Gradle의 `test --tests '*ReservationTimeValidatorTest'` | RED, 검증기·오류 타입 부재로 컴파일 실패 |
| 시간 단위 검증 | 최소 구현 후 같은 단위 테스트 명령 | GREEN, 36개 |
| 연도·윤년 경계 추가 후 전체 회귀·JAR | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | PASS, 84개, 실패·오류·skip 0, 21초 |
| 문서·API 계약 | `python3 scripts/validate_docs.py` | PASS, 20개 동작·16개 계약 예제·상태/필드 검사 |
| PR 출발 규칙 | `python3 -m unittest discover -s scripts/tests -v` | PASS, 7개 |
| 독립 최종 검토 | 변경 5개 파일·계획·요구사항·실제 XML 대조 | 차단 결함·후속 보완 제안 없음, 상대 승인과 구분 |

전체 84개는 기존 44개와 새 시간 단위 테스트 40개다. 기존 DB 테스트는 실제 PostgreSQL을 사용하며,
새 시간 검증은 고정 Clock에서 얻은 Instant를 입력한 JUnit 단위 테스트다.
이를 동시 예약 84건이나 실제 예약 API 수용 검사로 해석하지 않는다.
실행에는 기존 전용 Docker 연결 설정을 적용했다.

```sh
export DOCKER_HOST=unix:///run/studyroom-docker/docker.sock
export TESTCONTAINERS_HOST_OVERRIDE=127.0.0.1
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/run/netsec-studyroom-wonjin/api/docker.sock
./backend/gradlew -p backend clean test bootJar --no-daemon --console plain
```

## 확인한 경계

- 최소 30분·최대 180분, 영업 시작 09시·종료 22시, 오늘·13일 뒤 허용.
- 동일 시각·역전·과거·now와 동일·14일 뒤·영업 외·다음 서울 날짜 종료 거절.
- 시작·종료의 15분 경계, 초, 1나노초 입력 거절. 자동 반올림하지 않음.
- start와 now의 차이가 ±1나노초인 엄격한 미래 판정.
- 서울 자정 전후, UTC와 다른 날짜, 연말·윤년을 포함한 14개 날짜 계산.
- 서로 다른 오프셋으로 표현한 동등한 Instant 입력.
- 10~12시, 15분 단위, 최소 45분·최대 60분·2개 날짜로 바꾼 설정의 모든 필드 반영.
- 잘못된 정책 13종과 시설 시간대·필수 설정 누락 거절.
- 요청 시작·종료 누락과 표현 범위 밖 Instant는 시간 오류로 구분.

기존 Gradle 10 예정 제거 경고는 남아 있다. 로그에 경고가 없었다고 기록하지 않는다.

## 남은 범위와 위험

[사용 계약](../a07-reservation-time.md)의 공통 BookingPolicy/Clock 어댑터와 실제 예약 서비스 호출은 후속이다.
현재 검증기는 자동 등록되는 Spring 빈이 아니다. 선행 PR 병합 후 서비스 구성에 연결해야 한다.
실제 호출에서는 룸 잠금 이후 최신 서버 시각을 사용해야 하며 클라이언트 시각이나 잠금 전 시각을 전달하면 안 된다.
HTTP 400 매핑, 잘못된 JSON·오프셋 없는 문자열 거절, 인증·권한, 정원·DB 중복 방지,
동시 예약·제한 경합, 예약 화면·E2E는 이 작업에서 미구현·미실행이다.
적용된 Flyway·공통 Entity·의존성·보안·프론트는 변경하지 않았다.
기존 미커밋 초안·개발 DB·실행 중인 서버를 보존했고 배포·운영 DB 변경은 수행하지 않았다.

## PR #17 리뷰 반영 — 2026-12-15 UTC

고유민의 [리뷰](https://github.com/goyoomin/study-room-reservation-system/pull/17#pullrequestreview-6335334325)는
추가 차단 결함 없이 최신 dev 반영과 재검증을 요청했다. dev `243af0b71fd2f5f7efbb1cb86ff41f48d3b41fc6`를
개인 브랜치에 충돌 없이 병합한 커밋 `2ac0925f62c1fee2717ccc04a9c498363db477fd`를 검증했다.
시간 검증기·기존 테스트·기본 정책은 변경하지 않았으며 A04 룸 조회와 A07 공통 잠금을 함께 실행한다.

환경: Linux ARM64, Java 21.0.13.1+2/Gradle 9.9.3, Node 24.22.2/npm 11.19.1,
전용 Rootless Docker, 고정 PostgreSQL 17.12. 실제 DB 연결은 Testcontainers를 사용했다.

| 시각 UTC | 명령/범위 | 실제 결과 |
|---|---|---|
| 04:26~04:27 | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` 첫 실행 | 룸 조회 테스트 DB 기동 실패. RootlessKit의 임시 호스트 포트 32798이 이미 사용 중이었으며 98건 중 초기화 실패 1건. 성공으로 세지 않음 |
| 04:28:19~04:28:48 | 같은 소스·같은 전체 명령 재실행 | 실제 PG 포함 106건 성공, 실패·오류·skip 0, 실행 JAR 생성 |
| 04:27~04:28 | frontend의 `npm ci --no-fund`, `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | Node 4 + Vitest 7 성공, 타입·린트·빌드 성공 |
| 문서 정리 전 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -q` | OpenAPI·계약 사례 16건·문서 링크 및 PR 규칙 7건 성공 |
| 최신 dev와 diff 비교 | Flyway·의존성·보안·프론트 | 이 PR 자체 변경 없음 |

첫 실패의 포트를 강제 종료하거나 기존 서버를 변경하지 않았다. 새 Testcontainers가 다음 실행에서 정상 기동했다.
브라우저 E2E는 이 시간 코어 PR에서 실행하지 않았다. 정책/Clock 어댑터·잠금 후 현재 시각 재검증·실제 생성/동시성/API/화면은
후속 범위이며 이 결과를 전체 A07 완료로 해석하지 않는다. 원격 CI는 push 후 동일 head에서 확인해 PR 답신에 기록한다.
고유민 재승인·병합은 아직 수행되지 않았다.
