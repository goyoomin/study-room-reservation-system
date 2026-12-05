# A02 원진 담당 — 서버·DB 실행 골격 검증

- 담당: 송원진
- 검증 시각 UTC: 2026-12-04T06:11:18Z
- 코드 기준 SHA: `e77b0ba11e253eb5137c03c85e1732f6cb6ce1a8`
- 브랜치: `wonjin/feature-a02-backend-bootstrap` → PR 대상 `dev`
- 환경: Linux ARM64, Java Temurin 21.0.13.1+2, Gradle Wrapper 9.9.3,
  Rootless Docker 29.6.2, Compose 5.2.0, PostgreSQL 17.12
- 범위: 원진 담당 backend·DB Compose·공통 migration·백엔드 CI. 프론트 구현과 공통 API/ERD는 변경하지 않았다.

## 실행 증거

| 요구사항 | 실행 명령·검증 | 결과 |
|---|---|---|
| DB 실행 | `docker compose config -q`, `docker compose up -d --wait db` | PASS, healthy |
| 실제 DB | psql `SELECT version(); SELECT 1;` | PASS, PostgreSQL 17.12 / 1 |
| 데이터 보존 | 검증용 행 생성 → `up --force-recreate --wait db` → 동일 행 조회 → 검증 테이블 제거 | PASS |
| Java21 빌드·전체 테스트 | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | PASS, 29개 성공 / 실패·오류·skip 0 |
| 기본 서버·보안 | BootstrapTest | PASS, 6개 |
| DB 무결성·반복 migration | SchemaMigrationTest | PASS, 20개 |
| Entity 검증·실제 읽기 | JpaMappingTest | PASS, 2개 |
| 실제 기본 시간대 | RuntimeTimezoneTest: 서울 기본값에서 실제 main 실행 후 JVM·DB 세션 UTC 확인 | PASS, 1개 |
| Compose 암호 검증 | `python3 backend/scripts/verify_compose.py` | PASS, 올바른 암호 healthy / 기존 볼륨의 틀린 암호 unhealthy, 임시 자원 정리 |
| 실제 Compose DB 연결 | 실행 JAR의 GET `/api/v1/ops/health` | PASS, 200 / status UP |
| 잘못된 DB 비밀번호 | 별도 프로세스에 잘못된 비밀번호 주입 | PASS, 정상 상태 응답 없이 기동 exit 1 |
| DB 중단 구분 | BootstrapTest에서 실제 PostgreSQL 컨테이너 종료 후 health 조회 | PASS, 503 / status DOWN |
| 기존 문서·계약 | `python3 scripts/validate_docs.py` | PASS, OpenAPI 20개 동작·167개 참조·16개 계약 예제 유지 |
| 기존 PR 출발 규칙 | `python3 -m unittest discover -s scripts/tests -v` | PASS, 7개 |
| Wrapper 무결성 | 공식 배포 ZIP·Wrapper JAR SHA-256 비교 | PASS |
| CPU 아키텍처 | 고정한 PG manifest의 플랫폼 목록 확인 | PASS, linux/arm64·linux/amd64 포함 |
| 실제 GitHub backend-test | [실행 47279729217](https://github.com/goyoomin/study-room-reservation-system/actions/runs/47279729217), head `862b300` | PASS, 실제 Gradle 테스트·JAR 빌드·Compose 암호 검증 모두 성공 |
| 프론트 프록시 연결 | 실행 중인 검토용 Vite → 서버8090 → PostgreSQL | PASS, API health 200/UP; 화면 사용자 흐름 검증과 구분 |
| 고유민 환경 재현·승인 | 상대 팀원 수행 필요 | NOT RUN, 공동 A02 완료로 기록하지 않음 |

## 테스트가 확인한 범위

- 인증 전 API 차단, CSRF 없는 변경 거절, 비공개 운영·문서 경로 차단, 자동 개발 계정 미생성.
- 안전한 인증·CSRF 오류 응답, 쿼리 문자열 제외 instance, traceId, no-store.
- 회원·룸 정규화 및 고유성, 상태·정원·인원·시간 CHECK, 취소·해제 이력 일관성.
- 실제 `[start,end)` GiST 제약으로 룸·회원 예약 중복과 룸 제한 중복 차단.
- 인접 구간 허용, 시간대 오프셋이 다른 동일 시각 충돌, 취소·해제 후 재예약.
- 참조된 회원·룸 삭제 거절, 실패 트랜잭션 롤백, 반복 migration의 기존 데이터 보존.
- 다섯 Entity의 validate 기동 및 BIGINT·Instant·상태·JSONB의 실제 JPA 읽기.

## 검증 중 발견하고 해결한 사항

1. springdoc 3.2.1의 전이 의존성 때문에 MVC만 Boot 4.2.0으로 선택되어 기동 실패를 재현했다.
   `enforcedPlatform`으로 합의된 Boot 4.1.3 BOM에 맞췄으며 이후 전체 테스트와 실행 JAR 기동이 통과했다.
2. Testcontainers 이미지 이름 파서에는 tag와 digest를 함께 넘기지 않고 `postgres@sha256:…` 형태를 사용한다.
   Compose의 `postgres:17.12@sha256:…`와 동일한 다중 아키텍처 digest다.
3. `/tmp` noexec 환경의 네이티브 라이브러리를 위해 테스트 임시 폴더를 프로젝트 build 아래로 지정했다.
4. health에는 환경에 따라 probes groups가 추가될 수 있다. 필수 status와 민감정보 미노출을 검증하며 전체 JSON 동일성으로 판단하지 않는다.
5. 독립 코드 리뷰에서 DB 준비 검사의 암호 누락, 호스트 시간대 상속, 룸 이름 저장 형식 문제를 발견했다.
   세 문제를 각각 실패하는 검증으로 재현하고 수정한 뒤 전체 29개와 Compose 암호 검증을 통과했다.
   V001은 보존하고 데이터 정리 V002·저장 형식 CHECK V003을 분리했으며 V001 데이터의 ID·정원 보존도 검증했다.
6. Gradle 10에서 제거될 기능에 관한 경고가 있다. 현재 고정한 9.9.3의 테스트·빌드는 성공했다.
   다음 Gradle 메이저 업그레이드 시 플러그인 호환성을 다시 검증한다.

## 계획 조정과 공동 파일 영향

- 기존 B1/B2 범위를 실행 골격·공통 스키마·CI의 별도 커밋으로 나눠 원진 개인 브랜치의 한 PR에 담았다.
  병합을 대신 수행하지 않고 후속 스키마·CI까지 함께 검토할 수 있도록 준비했다.
- V001~V003을 사용했다. 이미 적용된 V001의 파일 내용과 SHA-256은 최초 커밋과 일치하며 변경하지 않았다. 다음 번호는 V004부터 조율한다.
- 루트 compose.yaml과 .env.example의 DB 설정을 추가했다. 유민의 프론트 프록시 연결 시 백엔드 주소는 8090을 사용한다.
- 프론트 의존성·잠금 파일·라우터·UI·공통 API/ERD·기존 문서 워크플로는 건드리지 않았다.
- 독립 내부 리뷰는 상대 팀원의 GitHub 승인을 대신하지 않는다. 원진 계정은 push 권한만 있고 admin/maintain 권한은 없다. dev 보호 활성은 확인했지만 required-status 세부 조회는 404여서 필수 backend-test 등록은 관리자 확인이 필요하다.
- 리뷰·CI 성공·필수 검사 등록·상대 환경 재현은 각각 확인해야 한다. 관리자 우회나 main/dev 직접 push는 하지 않는다.

## 남은 검증·구현

로그인·회원가입·예약·가용성·룸 관리 등의 제품 API와 화면 E2E는 아직 구현하지 않았다.
예약/제한 두 테이블 간 충돌은 아직 앱의 ROOM 잠금 로직이 없어 이 migration만으로 보장되지 않는다.
A07/A08/A10에서 공통 잠금 규약을 구현하고 실제 동시 요청·서로 다른 트랜잭션으로 검증해야 한다.
springdoc 의존성은 기동했지만 문서 경로는 비공개·비활성 상태이며 동적 API 문서·Swagger UI 기능은 후속 검증 대상이다.
운영 배포·운영 DB 변경·윈도우 서버 실행 검사는 수행하지 않았다.

후속 CI 기록: 위 원격 실행과 PR #6의 a01-docs/source-policy가 모두 성공했음을 확인한 후 이 기록을 갱신했다. 문서 갱신 커밋의 CI 결과는 PR Checks에서 별도로 확인한다. 서버는 서울 시간대를 입력한 실제 JAR로 재기동해 200/UP과 UTC 로그를 재확인했으며, 다른 프로세스의 잘못된 암호 기동은 exit 1이었다.


## PR #5 병합 후 최신 dev 기준 재검증 — 2026-12-04T15:30:40.942514+00:00

- PR #5는 송원진의 실제 승인 후 dev에 Squash Merge됐다. 병합 SHA: `07a46ddc8d843c31458d9bf7cf1726e489000c21`.
- 원진 개인 기능 브랜치에 최신 dev를 충돌 없이 반영했다. 코드 기준 SHA: `f204e91f5a2c076dbc7cdbde13787748564ddd0b`.
- 현재 작업 폴더에서 서버 `clean test bootJar`를 다시 실행해 29개 모두 성공, 실패·오류·skip 0을 확인했다.
- 프론트 `npm ci`, 테스트 4개, 타입 검사, 린트, 빌드가 모두 성공했다. 프론트 소스는 dev의 유민 변경 그대로다.
- 격리된 Compose 자격증명 검사도 정상·잘못된 암호 구분과 임시 자원 정리까지 성공했다. 기존 문서·API 계약 및 PR 규칙 7개 검사도 통과했다.
- 실행 중인 백엔드와 프론트 API 프록시는 모두 health 200/UP이었다. 실제 사용자 기능 화면이나 윈도우 브라우저 수동 검증을 뜻하지 않는다.
- 원진 담당 구현·로컬 검증·PR 제출은 완료했다. PR #6의 고유민 승인·dev 병합, 관리자 필수 CI 등록 확인과 두 환경 교차 재현은 남아 있다. 공동 A02 이슈 #4는 닫지 않았다.
- 이 변경의 최신 원격 backend-test/frontend-check/a01-docs/source-policy 결과는 PR #6 Checks에서 확인한다.


## 2026-12-05 공백 정규화 리뷰 보완

- 리뷰: https://github.com/goyoomin/study-room-reservation-system/pull/6#pullrequestreview-6200851529
- 실행 시각 UTC: 2026-12-05T06:13:35.233899+00:00
- 기준: 기존 PR head1827da6에 대한 후속 수정. Java21/PG17/Gradle 등 기존 환경과 의존성은 동일하다.
- 공백의 의미는 Unicode17 White_Space 25자로 명시했고 Java 공통 함수와 PostgreSQL V004 함수가 같은 결과를 내도록 했다.
- 최초 RED 검증: 탭으로 감싼 이름/이메일·공백만 있는 필드의 DB 검사가 실패했으며, 기존 DB의 충돌을 거절하는 테스트도 실패했다. Java 경계 제거 기대값도 실패를 확인한 뒤 구현했다.
- GREEN 명령: `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain`. 총44개 성공, 실패·오류·skip0.
- 내역: 기존 Bootstrap6/JPA2/시간대1, Schema23, Java 정규화3, V003 업그레이드9.
- 실제 PG에서 25자 각각의 경계 처리·빈 필드 차단·서버/DB 결과 일치 및 내부 공백 보존을 확인했다.
- 정상 데이터 업그레이드는 ID·예약 FK·해시·설명을 보존했다. 이메일/룸 이름 충돌 또는 공백만 있는 기존 필드가 있으면 무변경 롤백하고 V004 이력이 남지 않음을 확인했다. 통제된 값 수정 후 재시도·재실행도 성공했다.
- V001~V003은 HEAD1827da6의 원본과 바이트/SHA-256이 동일하다. 기존 migration 수정·계정 병합·행 삭제·운영 DB 변경은 하지 않았다. 다음 migration 번호는 V005다.
- 기존 문서 검사도20개API·23schemas·167refs·16계약예제로PASS, PR규칙7개도PASS. 프론트 코드/의존성/워크플로는 바꾸지 않았다.
- 공통 API/ERD/요구사항 설명은 경계 공백의 구현 세부안을 반영했으며, 상대의 새 승인 완료로 기록하지 않는다. 제품 입력 API는 아직 없어 A03/A06에서 이 Java 함수를 입력 처리에 연결해야 한다.
- DB 장애 테스트 뒤 풀 종료 경고와 기존 Gradle10 예정 제거 경고가 있으나, 이번44개검사·JAR빌드는 성공했다. 테스트 경고를 무경고 성공으로 기록하지 않는다.
- PR6의 실제 원격 검사 결과는 해당 최신 커밋의 Checks에서 확인한다. 재승인·병합은 별도다.
