# StudyRoom 백엔드

## PostgreSQL 실행

Java 21과 Docker Compose가 필요합니다. 저장소 루트에서 `.env.example`을 `.env`로
복사하고 `DB_PASSWORD`를 개인 개발용 임의 비밀번호로 바꿉니다. `.env`는 Git에 포함하지 않습니다.

```sh
docker compose up -d --wait db
docker compose exec db sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" psql -w -h db -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT version(); SELECT 1;"'
docker compose stop db
docker compose start db
```

DB 포트 기본값은 `127.0.0.1:5432`입니다. 다른 작업과 충돌하면 `.env`의 `DB_PORT`를 변경합니다.
DB 내용은 이름 있는 Docker 볼륨에 보관하므로 컨테이너 재생성 후에도 유지됩니다.
준비 검사는 TCP 서비스 주소로 실제 암호 인증 후 SELECT 1을 수행합니다. 기존 볼륨의 비밀번호는
`.env`만 수정해도 자동 변경되지 않습니다. 이 경우 unhealthy를 확인하고 DB 내부 계정 암호와 환경값을 일치시킵니다.
`docker compose down`은 컨테이너·네트워크를 제거하고 볼륨을 보존합니다.
`docker compose down -v`는 DB 데이터를 삭제하므로 평상시 정지 명령으로 사용하지 않습니다.

PostgreSQL 17.12의 다중 아키텍처 이미지 digest를 고정했습니다. 서버·DB는 UTC로 처리하고,
영업 날짜와 화면 표시는 Asia/Seoul로 변환합니다.

## 서버 실행과 검사

Compose가 `.env`를 읽어도 별도로 실행한 Java 프로세스에 변수가 자동 전달되지는 않습니다.
다음은 저장소 루트에서 시작하는 Bash 예시입니다. `.env` 값은 셸에서도 읽을 수 있게 작성합니다.

```sh
set -a
. ./.env
set +a
cd backend
./gradlew bootRun
```

기본 서버는 `127.0.0.1:8090`에서 실행합니다. 다른 터미널에서 다음을 확인합니다.

```sh
curl --fail http://127.0.0.1:8090/api/v1/ops/health
cd backend
./gradlew clean test bootJar
```

정상은 HTTP 200과 `status=UP`, DB 장애는 HTTP 503과 `status=DOWN`으로 판단합니다. 환경에 따라 groups 같은 추가 필드가 있을 수 있습니다.
DB 주소·자격증명·스택 등 상세 상태는 공개하지 않습니다. 접속 비밀번호가 잘못되면 Flyway/JPA
초기화에서 기동에 실패해야 하며, DB 없는 서버를 정상이라고 기록하지 않습니다.
`/api/v1/ops/health`는 제품 API와 별개인 A02 운영 상태 경로입니다. 회원·세션 제품 API는 [A03 안내](../docs/a03-auth.md)에 정리했습니다.
Swagger UI와 자동 생성 API 문서는 기본적으로 꺼 두었습니다.

Jupyter에서는 프론트 개발 서버와 별도로 백엔드를 실행합니다. 유민 담당 프론트의
`DEV_API_PROXY_TARGET`을 `http://127.0.0.1:8090`으로 설정하면 `/api` 프록시를 연결할 수 있습니다.
가입·로그인·내 계정 화면은 이 프록시를 통해 세션 API와 연결됩니다.

## 보안 경계

- GET health/CSRF/공개 룸 조회와 POST 가입·로그인만 익명 허용합니다. 나머지 기능은 인증·역할을 검사합니다.
- 공개 룸·가용성 조회와 예약 생성·운영자 예약 조회를 연결했습니다. 선행 PR 승인·병합 상태는 별도로 확인합니다.
- 기본 Spring Security 개발 계정과 무작위 비밀번호 생성을 제외했습니다. 기본 관리자도 자동 생성하지 않습니다.
- CSRF 보호를 유지합니다. 토큰 없는 변경 요청은 403, 익명 비공개 요청은 401 Problem Details입니다.
- 세션은 idle 30분, HttpOnly, SameSite=Lax입니다. HTTPS 운영 시 `SESSION_COOKIE_SECURE=true`가 필수입니다.
- 기본 서버 주소는 loopback입니다. 컨테이너 배포 시 `SERVER_ADDRESS=0.0.0.0`과 네트워크 접근 통제를 함께 구성합니다.
- 테스트는 실제 PostgreSQL Testcontainers를 사용합니다. Docker 접근 실패를 테스트 skip으로 처리하지 않습니다.

## 고정 버전과 실행 환경

Java 21, Spring Boot 4.1.3, Gradle Wrapper 9.9.3, springdoc 3.2.1을 사용합니다.
Boot BOM이 Security·Hibernate·Flyway·JUnit·Testcontainers 버전을 관리하며 임의로 개별 최신화하지 않습니다.
springdoc의 전이 의존성이 Boot 일부 모듈을 4.2.0으로 올리는 것을 실제 확인하여
Gradle `enforcedPlatform`으로 4.1.3 BOM을 적용했습니다.
Wrapper 배포 파일의 SHA-256과 생성된 Wrapper JAR의 공식 SHA-256을 대조했습니다.

공식 근거: [Boot 4.1 지원 환경](https://docs.spring.io/spring-boot/4.1/system-requirements.html),
[Gradle BOM 지원](https://docs.spring.io/spring-boot/4.1/gradle-plugin/managing-dependencies.html),
[springdoc 호환표](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot).

`/tmp`가 noexec인 Jupyter에서는 테스트 JVM의 임시 경로를 `backend/build/tmp/test`로 지정합니다.
Rootless Docker의 접속·호스트·socket override 값은 실행 환경에서 공급하며 저장소에 개인 경로를 고정하지 않습니다.
처음 사용하는 환경은 `docker version`의 Server와 임시 PostgreSQL 실행을 먼저 확인합니다.

## 공통 스키마와 다음 기능의 계약

`V001__core_schema.sql`은 회원·룸·예약·제한·감사 로그를 만들며 개발용 계정이나 예약 데이터를 넣지 않습니다.
이미 적용한 migration은 수정하지 않고 다음 번호의 파일로 변경합니다. 현재 V001을 선점했으며,
V002는 기존 룸 이름의 앞뒤 공백 정리, V003은 정리된 저장 형식의 CHECK입니다.
V004는 명시적인 경계 공백 함수·CHECK·룸 이름 고유 인덱스를 보완합니다. 다음 번호는 V005부터 송원진과 조율합니다.
Flyway clean은 비활성화했고, JPA는 스키마를 생성하지 않고 validate합니다.
최초 로컬 개발 DB에서는 extension을 만들 수 있는 계정을 사용합니다. 운영 DB의 migration/애플리케이션 계정 권한 분리는 후속 배포 단계에서 정합니다.

예약의 동일 룸·동일 회원 중복 및 제한의 동일 룸 중복은 ACTIVE 행에 대한 `[start,end)` GiST 배타 제약으로 방어합니다.
취소·해제 행은 배타 제약 대상에서 제외됩니다. FK 삭제는 RESTRICT이며 운영 기록을 연쇄 삭제하지 않습니다.
시간·상태·취소/해제 메타데이터·이메일 정규화·룸 이름 정규화 고유성도 DB에서 검증합니다.

예약과 제한은 서로 다른 테이블이므로 배타 제약만으로 두 테이블의 충돌을 막을 수 없습니다.
A07/A08/A10 및 룸 상태·정원 변경은 반드시 다음 공통 규약을 구현해야 합니다.

1. READ COMMITTED 트랜잭션에서 해당 ROOM 행을 PESSIMISTIC_WRITE/SELECT FOR UPDATE로 먼저 잠급니다.
2. 잠금 이후 룸과 예약·제한을 재조회해 최신 상태·겹침·정원·시각을 검증합니다.
3. 생성·취소·해제·룸 변경과 감사 기록을 같은 트랜잭션에서 반영합니다.
4. flush 또는 commit의 배타 제약 위반은 트랜잭션 바깥에서 409로, 잠금 타임아웃·데드락은 503으로 변환합니다.

현재 예약 생성은 [공통 잠금](../docs/room-locking.md)과 [예약 생성 안내](../docs/reservation-create.md)를 따릅니다.
룸→회원 잠금과 실제 PostgreSQL의 예약 경합을 검증했습니다. 취소·제한·룸 관리 쓰기는 담당 기능에서 연결해야 합니다.
A02 DB 제약 검사와 후속 HTTP 경합 검사 결과는 각 검증 기록에서 구분합니다. 검색 인덱스는 실제 쿼리/실행 계획을 기준으로 정합니다.
A03 권한 변경의 감사 허용 목록과 관리 명령은 [인증 문서](../docs/a03-auth.md)에 정리했습니다. 룸·제한 변경 이력은 후속 기능입니다.

## 경계 공백과 V004 업그레이드

탭·줄바꿈·NBSP·전각 공백 등을 포함한 Unicode 17.0 White_Space 25자를 공통 기준으로 고정했습니다.
Java `TextNormalizer.trimBoundaryWhitespace`와 SQL `studyroom_trim_whitespace`의 결과를 같은 입력으로 검증합니다.
자세한 문자 목록은 [문자열 경계 공백](../docs/requirements.md#문자열-경계-공백)을 따릅니다.
문자열 내부 공백과 대소문자는 그대로 보존합니다. 이메일 소문자화는 기존의 별도 정책입니다.
U+200B와 U+FEFF는 이 문자 집합에 속하지 않습니다. 비밀번호와 설명에 함수를 일괄 적용하지 않습니다.
A03 가입은 이름/이메일에 이 기준을 적용합니다. 이메일 소문자화는 DB 함수를 사용해 고유 키와 일치시킵니다.
A06 룸 입력도 이 공통 기준을 사용해야 합니다.

V004는 데이터 변경이 없는 스키마 migration입니다. 검사 중 쓰기를 잠그고 기존 행이 새 기준에 맞지 않으면
안전하게 실패합니다. 회원·룸을 자동 합치거나 행을 삭제/변경하지 않으며, 실패한 함수·제약·인덱스 변경은 함께 롤백됩니다.
로그에는 문제 행의 이메일·이름·비밀번호 해시를 넣지 않습니다. 이 경우 기존 V003 값과 참조를 보존한 채 다음을 수행합니다.

1. 접근 통제된 개발/관리 DB 연결에서 대상 ID를 확인합니다. 외부 이슈·로그에 실제 값을 게시하지 않습니다.
2. 정상화하면 중복되는 이메일·룸 이름이나 빈 필드가 있는지 확인합니다. 계정·예약의 소유권을 임의로 합치지 않습니다.
3. 소유자가 확인한 값으로 명시적으로 수정한 후 같은 V004를 재시도합니다. 이 절차를 Flyway repair나 기존 파일 수정으로 대체하지 않습니다.

정상 V003 데이터의 ID·예약 FK·해시·설명 보존, 충돌 시 무변경 롤백, 통제된 수정 후 재시도는 별도 Testcontainers DB에서 검증합니다.
정규화 함수는 IMMUTABLE 인덱스 식이므로 향후 문자 범위를 바꿀 때는 새 migration에서 인덱스도 재구성해야 합니다.
실제 운영 데이터 정리나 운영 배포는 이 변경에서 수행하지 않습니다.

## 자동 검증

개인 기능 PR의 `backend-test`는 Java 21에서 `clean test bootJar`를 실행합니다.
경로 필터·Docker 실패에 따른 skip·빈 성공 job은 사용하지 않습니다. 의존성 잠금 파일과 Wrapper를 함께 커밋합니다.
상대 승인과 함께 관리자가 실제 backend-test 실행을 확인한 후 필수 검사로 등록해야 합니다.
A12-1은 backend-test에 실제 실행 이미지/Compose 검사를 추가합니다. 필수 작업 이름과 프론트 워크플로는 유지합니다.

`python3 backend/scripts/verify_compose.py`는 저장소 루트에서 실행합니다. 무작위 이름의 별도 프로젝트·볼륨으로
정상 암호와 기존 볼륨의 잘못된 암호를 구분하고 해당 검증 자원만 삭제합니다. 개발용 DB는 건드리지 않습니다.

테스트는 실제 PostgreSQL에서 스키마 적용·반복 migration·V001 데이터 업그레이드·정규화·FK·CHECK·GiST 충돌·롤백·JPA 읽기와
health 정상/DB 장애·보안 오류 응답을 확인합니다. 회원가입·로그인·가용성·예약 생성·운영자 예약 조회와 실제 화면 E2E를 연결했습니다.
내 예약·취소·룸 운영 관리·제한 시간은 후속 기능이며 전체 A11 수용 검증은 완료하지 않았습니다.
자세한 설계는 기존 docs의 요구사항·ERD·공통 잠금 규약을 따릅니다.

## 백엔드 컨테이너 실행

[A12-1 실행 안내](../docs/backend-container.md)에 JAR 검사→이미지 빌드→app 프로필 기동,
일회성 관리 명령, 포트 변경, 중지와 데이터 보존, 실제 장애 검사를 정리했습니다.
기본 Compose 실행은 DB만 시작합니다. backend는 미리 만든 이미지를 사용합니다.
python3 backend/scripts/verify_backend_container.py는 자기 임시 프로젝트/볼륨/이미지로 실제 8개 그룹을 검사하고 정리합니다.
[검증 기록](../docs/test-results/a12-backend-container.md)에는 중간 실패와 환경 한계도 포함합니다.

python3 backend/scripts/verify_build_context.py는 실제 Docker CLI의 전송 tar를 가상 파일로 검사해 개인 env/소스/로그 제외 회귀를 확인합니다.
