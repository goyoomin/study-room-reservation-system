# A05 가용성 서버 기반 검증 기록

작성자 송원진. 기준 dev5109f7d, 브랜치 wonjin/feature-a05-availability-core.
A05-1 제출 당시 검증한 제품 소스는 `f6e4774e418fe21f1c7bd10fbe171769bffee318`로 고정했다. 테스트는 커밋 전 동일 소스 트리에서 실행했다.
이 검증 기록은 별도 문서 커밋으로 추가하며, 상대 승인과 A05 전체 완료로 표시하지 않는다.

## 범위와 환경 (A05-1 제출 당시)

Java21·Boot4.1.3·Gradle9.9.3, Linux ARM64, 전용 Rootless Docker29.6.2/Compose5.2.0·PostgreSQL17.12 고정 digest.
시간 계산 코어는 순수 Java/JUnit이며 DB에 연결하지 않는다. 기존44개 전체 회귀는 실제 PostgreSQL Testcontainers를 포함한다. 아래 첫 기록은 A05-1 제출 시점의 기록이다.
A03/A04 미병합 코드는 가져오지 않았으며 API·화면·DB 조회·보안·의존성·마이그레이션은 변경하지 않는다.

## 테스트 우선 검증

- 기준 clean test bootJar의 기존44개 통과/skip0 확인.
- 코어/값 객체가 없는 상태에서 새 경계 검사의 컴파일 실패를 확인한 후 구현했다.
- 기본 운영시간·now/나노초·서울 날짜·14개날짜·인접/부분겹침·여러날 제한·순서/중복·호출자 설정·불변 결과를 검사한다.
- 200개 고정시드 사례에서 Instant 겹침 결과를 별도 정수 슬롯 점유 배열과 대조한다. 성능 벤치마크는 아니다.
- 합의 밖 시간대 허용 회귀를 먼저 실패로 확인한 뒤 Asia/Seoul 제약을 추가했다.

## 후속 검증 (A05-1 제출 당시)

공개 GET/DB의 ACTIVE 선택·비활성 룸404·HTTP 오류 코드·예약/제한 취소 뒤 복구·화면/캐시·실제 브라우저는 아직 미구현/미실행이다.
A04 병합 후 공통 BookingPolicy/Clock과 연결하여 검증한다. 현재 결과를 제품 A05 전체 기능 성공으로 세지 않는다.

## 최종 로컬 결과 (2026-12-07 UTC)

| 시각 | 명령/검사 | 실제 결과 |
|---|---|---|
| 18:05경 | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` 기준 검사 | 기존44개 PASS, 실패/오류/skip0 |
| 18:09경 | 같은 명령의 최종 전체 검사 | 66개 PASS = 기존44 + 계산22, 실패/오류/skip0, 실행 JAR 생성 |
| 18:10경 | `python3 scripts/validate_docs.py` | OpenAPI20 operations/23 schemas/16 요청 계약과 문서 링크 PASS |
| 18:10경 | `python3 -m unittest discover -s scripts/tests -q` | PR 경로 규칙7개 PASS |
| 제출 전 | `git diff --cached --check` 및 staged/작성자/비밀값 검사 | 신규 계산/테스트/안내5개만 포함, 송원진 신원·개인 설정 제외·패턴 검사 PASS |

계산22개에는 운영시간26슬롯·now 일치/초/나노초·서울 자정·연말/월말·최종 예약 날짜·변경 가능한
단위/시간/기간·반개구간 인접/부분 겹침·여러날 제한·영업 밖 구간·중복/비정렬·입출력 불변·무효 범위/설정·
합의 밖 시간대 거절과 고정시드200개 정수 점유 배열 대조를 포함한다.

코어 변경은 Java뿐이며 프론트/의존성은 그대로여서 로컬 프론트 전체 검사를 반복하지 않았다.
현재 기준 dev의 원격 frontend-check는 기존 실행 골격의4개 검사·타입·린트·빌드를 수행한다.
A03의 integration-test와 A04의 룸 화면 검사는 각 미병합 PR의 검사이며, 이 코어 브랜치의 검사로 합산하지 않는다.

독립 검토자는 새6개 파일과 계획/계약/연결 문서를 읽고 XML66개 성공을 직접 합산했다.
코어 범위의 확정 결함은 없고 A04의 실제 BookingPolicy와 후속 변환 예시가 일치한다고 회신했다.
검토자가 테스트를 재실행했거나 고유민이 승인했다고 기록하지 않는다.

Gradle10 호환성 deprecated 경고와 JVM CDS 경고, DB 장애 주입 후 종료 과정의 Hikari 경고가 남는다.
이 경고를 테스트 실패/미실행으로 숨기지 않았으며 전체 결과는 실패/오류/skip0이다.
원격 CI 결과는 제출 PR의 해당 head와 로컬 작업 기록에서 별도로 확인한다.

## A05-2 활성 점유 조회 추가 검증 (2026-12-08 UTC)

PR12의 완료 범위를 계산 코어와 DB 조회 기반으로 확장한다. 기존 코어 검증 기록/커밋은 보존한다.
A04 PR8은 수정 전, A03 PR10과 PR12는 승인 전임을 확인했다. 실제 운영/개발 DB·실행 서버는 바꾸지 않았다.

- 기준66개 전체 clean test bootJar PASS/skip0 후 조회 테스트를 추가했다.
- Repository 부재로 실패하는 테스트를 먼저 확인한 뒤 읽기 전용 JdbcTemplate 조회를 구현했다.
- 실제 PostgreSQL17에서 신규15개 통합 테스트 PASS/skip0. ACTIVE 룸/상태/실제겹침/다른룸/인접/여러날 제한/UTC·마이크로초/불변/BIGINT/DB장애를 검증했다.
- 임시 DB의 커밋된 예약·제한을 읽어 기존 계산기에 전달했다. 취소/해제 전22슬롯, 상태 변경 후26슬롯으로 회복되는 것을 확인했다.
  이는 데이터 조회 통합 검증이며 취소/해제 HTTP API 검증이 아니다.
- 현재 읽기는 READ COMMITTED다. 상태/예약/제한의 동시 쓰기와 단일 시점 일치 또는 예약 성공은 보장하지 않는다.

신규 전체 회귀는 clean test bootJar로81개(기존44+계산22+조회15) PASS, 실패/오류/skip0을 확인했다.
실행 계획 검증은 별도 무공개 포트 임시 PostgreSQL에 기존 migration을 파일별 트랜잭션으로 적용한 후 수행했다.
가상 룸12개/365일에 ACTIVE/CANCELLED 예약35,040행, ACTIVE/RELEASED 제한8,760행을 만들고
제품과 동일 SQL을 PREPARE로 바인딩하여 EXPLAIN (ANALYZE,BUFFERS,FORMAT JSON)을 실행했다.
대상 날짜의 예약4행·제한1행을 반환했고 기존 reservations_room_id_index/closures_room_id_index를 사용했다.
이 표본에 대한 계획 확인이며 실서비스의 부하·지연시간을 보장하는 벤치마크가 아니다. 새 인덱스는 추가하지 않았다.
근거는 로컬 `.cache/studyroom-a05-query-plan/{summary,reservations,closures}.json`에 저장했다.
초기 계획 측정 스크립트는 V004의 LOCK TABLE을 autocommit으로 실행해 실패했다.
테스트용 초기화를 파일별 명시 트랜잭션으로 고친 뒤 성공했으며 제품 migration은 변경하지 않았다.
최종 독립 검토와 커밋은 확인 후 아래에 기록한다.
공개 HTTP·공통 정책/Clock·날짜/슬롯 화면·캐시/E2E 연결은 여전히 후속이며 A05 전체 완료로 표시하지 않는다.

정밀도 후속 회귀에서 PG JDBC가 조회 범위의1ns 교집합을 반올림으로 누락하는 것을 먼저 FAIL로 확인했다.
입력 시작을 마이크로초 내림, 종료를 올림 바인딩하는 최소 수정 후 예약·제한 양쪽과 정확한 인접 구간을 재검증한다.
저장 정밀도를 나노초로 바꾼 것은 아니며, 실제 날짜 API의 자정 경계에는 영향을 주지 않는다.

## A05-2 최종 제품 소스와 전체 결과

검증한 제품 소스는 `cff7c3e72b6980c802c528a412019e51b52c4049`로 고정했다.
검사는 커밋 전 동일 제품 소스 트리에서 수행했고 검증 기록은 별도 문서 커밋으로 남긴다.

| 실행 시각 UTC (2026-12-08) | 명령/검사 | 실제 결과 |
|---|---|---|
| 작업 시작 시 | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | 기존66개 PASS, 실패/오류/skip0 |
| 05:56경 | 조회 Repository 통합 테스트 | 실제PG15개 PASS, 실패/오류/skip0 |
| 06:00경 | 같은 명령의 첫 전체 회귀 | 81개 PASS, 실패/오류/skip0 |
| 06:03~06:05 | 조회 window1ns 경계 회귀→보완 후 같은 전체 명령 | 먼저 실제 누락 FAIL 확인, 최종82개 PASS = 기존44+계산22+조회16, 실패/오류/skip0·JAR 생성 |
| 문서 정리 시 | `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -q` | OpenAPI20 operations/23 schemas/요청16·링크 및 PR경로7 PASS |
| 제출 전 | staged diff/whitespace/신원/비밀 패턴 검사 | 조회 제품·테스트·안내3개만 포함, 실제 송원진 신원, 개인설정·실제 비밀값 미포함 |

신규 코드는 Java 조회 계층뿐이므로 로컬 프론트 검사를 반복하지 않았다. 원격 CI는 새 head에서 별도로 확인한다.
기존 dev/운영 DB·서버에는 변경하지 않았고 EXPLAIN용 임시 컨테이너가 정리된 것을 확인했다.
독립 최종 검토자가 전체 변경8파일과 계약/계획, 정밀도 보완을 읽고 남은 확정 결함이 없다고 회신했다.
최신 XML82개 합산·수정 전 FAIL/수정 후 회귀·빌드 로그·실행 계획을 직접 확인했으며 테스트 재실행은 하지 않았다.
이 검토는 고유민 승인이나 병합 준비 완료를 대신하지 않는다. 상대 승인/병합/배포는 수행하지 않는다.

## PR #12 리뷰 반영 — 2026-12-15 UTC

고유민의 [리뷰](https://github.com/goyoomin/study-room-reservation-system/pull/12#pullrequestreview-6334952257)는
추가 차단 결함 없이 최신 dev 반영과 재검증을 요청했다. dev `243af0b71fd2f5f7efbb1cb86ff41f48d3b41fc6`를
개인 브랜치에 충돌 없이 병합한 커밋 `b16c6c80d863ae90d4a82b36f888d026bc321169`에서 검증했다.
가용성 제품 코드·기존 테스트는 변경하지 않았으며 새 dev의 룸 조회·잠금 코드가 함께 실행된다.

환경: Linux ARM64, Java 21.0.13.1+2, Gradle 9.9.3, Node 24.22.2/npm 11.19.1,
전용 Rootless Docker와 고정 PostgreSQL 17.12, Playwright 1.65.2/Chromium 159.
실행은 2026-12-15 04:26~04:28 UTC에 수행했다. 필요한 Docker/브라우저 런타임은 로컬 환경변수로 지정했다.

| 검증 명령/범위 | 실제 결과 |
|---|---|
| `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | 실제 PG 포함 104건 성공, 실패·오류·skip 0, 실행 JAR 생성 |
| frontend의 `npm ci --no-fund`, `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | Node 4 + Vitest 7 성공, 타입·린트·빌드 성공 |
| `npm run test:browser -- --workers=1` | 가상 API의 320/375/1280px 목록·상세 6건 성공, 2.5초 |
| `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -q` | OpenAPI·계약 사례 16건·문서 링크 및 PR 규칙 7건 성공 |
| 최신 dev 대비 Flyway·백엔드 의존성/lock·프론트 lock | 변경 없음 |

브라우저 6건은 룸 화면의 모의 API 회귀이며 실제 예약 생성 E2E가 아니다. A03 및 가용성 공개 API/화면은 이 PR에
추가하지 않았다. PostgreSQL 조회는 여전히 READ COMMITTED 안내용이며 쓰기 잠금이나 단일 시점 스냅샷을 보장하지 않는다.
기존 개발 DB·서버는 변경하지 않았다. 원격 CI는 push 후 동일 head에서 별도로 확인하고 PR 답신에 기록한다.
고유민 재승인·병합은 아직 수행되지 않았다.

## PR12 A03 병합 이후 재검토 반영 — 2026-12-16 UTC

고유민의 [재검토](https://github.com/goyoomin/study-room-reservation-system/pull/12#pullrequestreview-6375020074)는
최신 dev 반영, 새 head의 integration-test 확인, A03 병합 상태 안내 갱신을 요청했다.
실제 dev8b150161baba71f557f98ef6266716d62c2a6508을 조회하고 개인 브랜치에 충돌 없이 병합했다.
병합 커밋은737a8e9f19e2cac6dab8156d5cece8debce82f3c이며 이 제품 소스에서 아래 검사를 수행했다.
가용성 계산·조회 제품 코드와 기존 단언은 이전 ceaf858과 diff0이다.
인증·룸 경로·세션·공통 의존성/잠금 파일·Flyway는 dev의 결과를 그대로 상속한다.

검사 환경: Linux ARM64, Java21.0.13.1+2, Gradle9.9.3, PostgreSQL17.12,
Node24.22.2/npm11.19.1, Playwright1.65.2/Chromium159. 실행 시각은16:02~16:06 UTC이다.
Docker host/socket/브라우저 라이브러리 경로는 로컬 환경변수로 공급하며 소스에 개인 경로를 추가하지 않았다.

| 명령/범위 | 실제 결과 |
| --- | --- |
| clean test bootJar --no-daemon --console plain --max-workers=2 | CPU2 환경에서 실제PG 포함123건, 실패·오류·skip0, BUILD SUCCESSFUL48s, exit0 |
| npm ci/test/typecheck/lint/build | Node4+Vitest18, 타입·린트·프로덕션 빌드 exit0 |
| verify_auth_e2e.py 원본 main 실행·실패 stderr 진단 추가 | 실제PG/JAR/Jupyter Vite/Chromium5건,19.4s, exit0 |
| npm run test:browser -- --workers=1 | 모의API 룸 목록/상세320·375·1280px6건,2.3s, exit0 |
| python3 backend/scripts/verify_compose.py | 임시DB 준비·오류 로그 입력 미노출·암호 불일치 unhealthy3건, exit0 |
| 문서/API 검사·PR 규칙 단위검사 | OpenAPI20동작/23schema/16계약사례 및7단위검사 통과 |

최초 표준 E2E 실행은 Docker run이 exit1로 중단됐다. 브라우저가 실행되지 않았고 뒤 검사를 성공으로 세지 않았다.
원본 실행기의 run에 실패 stderr만 수집하는 로컬 진단을 추가해 같은 main을 다시 실행했으며 제품/테스트 파일은 바꾸지 않았다.
진단 실행과 원격 CI의 표준 실행 결과를 구분한다. 최초 Docker 오류의 근본 원인은 확정하지 않았다.

5개 실제 브라우저 검사는 상속한 인증·룸 이동·권한 변경/세션 철회 범위다.
가용성 공개 API·슬롯 화면이나 예약 생성 E2E 성공으로 해석하지 않는다. 해당 연결은 별도 초안PR19 범위다.
A03 PR10은 병합됐고 A05 전체/후속 기능의 승인·병합이 완료된 것은 아니다.
원격 CI5개는 최종 push head에서 별도로 확인하고 PR 답신에 실행 링크와 함께 기록한다.
