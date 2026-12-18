# A07-2 예약 시간 검증 결과

- 담당: 송원진. 고유민 검토·승인 및 dev 병합 대기. 최신 통합 결과는 마지막 절을 기준으로 한다.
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

## A03 병합 후 최신 dev 통합 — 2026-12-18 UTC

기준 dev `8b150161baba71f557f98ef6266716d62c2a6508`, 기존 PR17 `4b986c590d781d97c9e7d0ff7daac27a65eacf2a`.
검증한 merge 제품 SHA: `97065ea104234d19d5c379318b5160e68e53beea`.
표준 merge는 충돌0이며 시간 검증기/오류 타입/기존40개 테스트의 내용은 이전 PR17과 같다.
인증·룸·프론트·서버/프론트 의존성 및 적용된 Flyway는 최신 dev와 동일하다. 새 정책/API/예약 생성 연결은 추가하지 않는다.
A03/A04와 공통 룸 잠금이 dev에 반영된 현재 상태로 사용 계약 설명만 갱신한다.

| 검증 | 명령/범위 | 실제 결과 |
|---|---|---|
| 서버 전체·JAR | `./backend/gradlew -p backend clean test bootJar --max-workers=2 --no-daemon --console plain` | PASS125건, 실패·오류·skip0,46초,exit0 |
| 프론트 | `npm ci --no-fund`, `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | PASS Node4+Vitest18/타입/린트/빌드,각exit0 |
| 실제 인증·공개 룸 브라우저 | `python3 backend/scripts/verify_auth_e2e.py` | PASS5개,19.7초,실제PostgreSQL/JAR/Jupyter경로Vite/Chromium |
| 모의 룸 반응형 | `npm run test:browser -- --workers=1` | PASS6개,exit0 |
| 기존 Compose DB | `python3 backend/scripts/verify_compose.py` | PASS3개,정상/오류로그값차단/잘못된암호구분 |
| 문서/계약·PR규칙 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v` | PASS20operation/23schema/16계약 및 규칙7개 |
| 기존 미리보기 보존 | 실행 전후 기존 서버 metadata 동일,UI/health조회 | 양쪽200,기존프로세스/데모계정변경없음 |

환경: Linux ARM64/Java21.0.13.1+2/Gradle9.9.3/Node24.22.2/npm11.19.1/고정PG17.12/Playwright1.65.2.
서버 테스트에는 기존 개인 Docker 연결과 ActiveProcessorCount2/Gradle worker2를 적용했다.
브라우저는 기존 개인 캐시의 공유 라이브러리/폰트 설정을 사용했다. 호스트 패키지를 설치하거나 서비스를 재시작하지 않았다.
로컬 기록 wrapper의 첫 시도는 명령 시작 전 파일 handle에 chmod를 호출해 실패했다. 경로 객체의 chmod로 수정한 후 원래 명령을 실행했다.
이 wrapper 실패를 제품/브라우저 테스트 실행이나 성공으로 세지 않는다. 실제 서버·프론트·브라우저 명령은 위 결과대로 완료됐다.
기존 Gradle10 예정 제거·색상환경 경고는 남아 있으며 경고가 없었다고 기록하지 않는다.

완료 확인 UTC: 2026-12-18T02:32:29.861259+00:00.
최종 문서 커밋의 원격 CI는 같은 SHA의 PR17 Checks/이슈16에 기록한다. 로컬 성공을 원격 성공으로 대신하지 않는다.
제품 내용 추가가 없는 동기화이므로 새 독립 리뷰를 파견했다고 기록하지 않는다. 양쪽 merge diff 대조와 기존 전체 검증을 실행했다.
인증/공개 룸 브라우저 성공은 예약 생성·가용성 API·예약/제한 경합·예약 화면·전체 A07/A11 수용 완료를 뜻하지 않는다.
상대의 실제 승인과 병합은 별도 대기다. 기존 서버/DB·미리보기/계정·원본 작업폴더의 미커밋 파일은 보존했다.

## A05 계산·조회 코어 병합 후 최신 dev 회귀 — 2026-12-18 UTC

송원진 실행. PR12가 고유민 승인 후 병합된 최신 dev `c218ec97bd9d17610fe3bf64d0fa4a6bfff2ba94`를 기존 PR17에 통합했다.
검증 제품 SHA: `03e20daae18e3e09cdeddfd052935997117dcd77`. 협업 문서의 PR12/PR17 이력 두 절만 충돌해 모두 보존했다.
원래 시간 검증기·오류·40개 테스트는 바이트 단위로 이전PR17/head599997a와 같다. 이를 제외한 제품/테스트·프론트·CI·의존성/lock·Flyway는 최신 dev와 같다.
이번에 직접 수정한 파일은 선행 상태/실제 결과/협업 문서3개뿐이며 dev에서 이미 병합된 A05 코어를 상속한다.
A05 API/화면 PR19 및 실제 예약 생성 PR21을 역병합하지 않았고 기본 정책이나 동작은 변경하지 않았다.

| 검증 | 명령/범위 | 실제 결과 |
|---|---|---|
| 전체 서버·실행JAR | `./backend/gradlew -p backend clean test bootJar --max-workers=2 --no-daemon --console plain` | PASS163건·실패/오류/skip0·50.43초·exit0 |
| 시간·가용 코어 XML 대조 | 시간40·계산22·점유조회16 | 기존125+dev상속38=163건, 세 코어 모두 실패/오류/skip0 |
| 프론트 독립 설치·테스트 | `npm ci --no-fund`, `npm test` | PASS Node4+Vitest18·각exit0 |
| 타입·린트·빌드 | `npm run typecheck`, `npm run lint`, `npm run build` | 각각 PASS·exit0 |
| 실제 인증·공개룸 브라우저 | `python3 backend/scripts/verify_auth_e2e.py` | PASS5개·19.2초·실제PG/JAR/Jupyter경로Vite/Chromium |
| 모의 반응형 | `npm run test:browser -- --workers=1` | PASS6개·2.4초·실제검사와순차실행 |
| Compose DB | `python3 backend/scripts/verify_compose.py` | PASS3개·정상/행값차단/잘못된암호구분 |
| 문서/명세·PR규칙 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v` | PASS20operation/23schema/16계약·규칙7 |
| 기존 화면·원본 보존 | metadata 바이트대조·UI/health·원본status | metadata동일·양쪽200·원본미추적8개유지 |

실행 환경: Linux ARM64/Java21.0.13.1+2/Gradle9.9.3/Node24.22.2/npm11.19.1/고정PG17.12/Playwright1.65.2.
개인 Docker 소켓·ActiveProcessorCount2/Gradle worker2와 기존 브라우저 라이브러리/폰트 캐시를 사용했다. 별도호스트설치·서비스변경·기존DB/계정변경은 없다.
확인 UTC: 2026-12-18T05:33:56.108729+00:00. 실제 명령별 시작/종료·검증 SHA·exit code를 로컬근거에 보관했다. Gradle10 예정 제거·JVM CDS·색상환경 경고는 그대로 구분한다.
최종 문서 SHA의 원격 CI5개는 실제 실행 후 PR17 Checks/이슈16에 기록하며 로컬성공으로 대신하지 않는다.
기존 고유민 리뷰의 최신 dev 반영·재검증 요청에 대한 유지보수이며 새 독립 리뷰를 파견했다고 기록하지 않는다.
인증/공개룸 브라우저5건은 예약생성·가용성API/화면·쓰기경합·전체A07/A11검증이 아니다.
고유민 실제 승인·dev병합과 후속PR21 연결은 별도다. 기존원본파일/미리보기/데모계정을 보존했고 자기승인·PR병합·배포는 수행하지 않았다.
