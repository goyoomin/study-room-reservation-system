# A12-2 PostgreSQL 백업·복원 리허설

원본 DB를 중지한 뒤 백업만으로 빈 DB를 복원하고 기존 데이터와 서비스 동작을 확인한다.
송원진의 A12 서버/DB 담당 범위이며 운영 DB를 복원하거나 A12 전체 완료를 선언하는 작업이 아니다.
[공동 파일 영향](collaboration.md), [실제 결과](test-results/a12-db-recovery.md)를 함께 확인한다.

## 실행

Java21, 개인 Docker Server, Python 문서 검증 의존성이 필요하다. 저장소 루트에서 실행한다.

~~~sh
python3 -m pip install -r scripts/requirements-docs.txt
python3 -m unittest discover -s backend/scripts/tests -v
./backend/gradlew -p backend test bootJar --no-daemon --console plain
python3 backend/scripts/verify_db_recovery.py
~~~

검사기는 기존 .env를 읽지 않고 DB 주소·백업 경로를 인수로 받지 않는다.
compose.yaml의 고정 PostgreSQL17.12 이미지와 개인정보를 숨기는 로그 설정을 재사용한다.
새 UUID 이름의 source/target 컨테이너와 루프백 임시 포트, 임의 암호, 가상 계정만 사용한다.
실제 개발 DB/미리보기/운영 DB에 연결하지 않는다. backend-test가 같은 명령을 건너뛰기 없이 실행한다.

## 검증 흐름

1. source에 실제 JAR을 기동해 Flyway/JPA 검증을 거친다. 가상 회원2명과 일회성 관리 명령의 운영자1명을 생성한다.
2. 룸2개, 활성/취소 예약, 활성/해제 제한, 감사 로그를 넣는다. 이 SQL fixture는 복원 상태를 만들기 위한 것이며 각 기능의 쓰기 API 검증을 대신하지 않는다.
3. source JVM을 종료하고 모든 public 테이블의 행, identity 시퀀스(last_value/is_called), 컬럼/기본값/필수값,
   FK/CHECK/배타 제약, 인덱스, 함수, 확장과 Flyway 이력을 메모리에 기록한다.
4. source 이미지 내부 pg_dump --format=custom으로 전체 단일 DB를 덤프한다. 새 파일만0600으로 만들고 실패/중단/잘못된 헤더는 제거한다.
5. source DB까지 중지한 뒤 target만 사용한다. 손상 백업 거절과 후반 제약 충돌 시 단일 트랜잭션 롤백을 먼저 검사한다.
6. 빈 target에 pg_restore --no-owner --no-privileges --single-transaction --exit-on-error로 복원하고 전후 상태를 대조한다.
7. target JAR을 새로 기동한다. Flyway/JPA와 이력 보존, 옛 세션401, 재로그인, 운영자 현황, 가용성,
   기존 예약409/새 예약201, identity 증가와 실제 FK23503/CHECK23514/GiST23P01을 확인한다.
8. finally에서 자기 JVM과 DB2개/익명 볼륨, 임시 백업을 정리한다. SIGTERM도 정리를 거친다.

후반 충돌 검사는 target에 가상 sentinel과 충돌할 인덱스만 만들어 post-data 제약 복원을 실패시킨다.
기존 sentinel 보존과 복원 객체/행의 전체 롤백을 확인한 뒤 자기 sentinel을 제거하고 정상 복원한다.
기존 DB 덮어쓰기나 pg_restore --clean은 사용하지 않는다.

PG17에서 dump의 varchar[]→text[] CHECK 표현은 복원 파싱 후 각 원소의 text cast로 재구성된다.
비교기는 두 고정 상태 문자열의 해당 cast 형태만 통일하고 이름·상태 값·조건·검증 여부는 유지한다.
동등 표현과 다른 상태 값의 비동등성을 단위 검사하고 복원 DB의 네 상태 CHECK도 실제23514로 확인한다.
행/시퀀스/다른 메타데이터는 그대로 비교한다.

custom 형식과 pg_restore의 의미는 [PostgreSQL17 pg_dump](https://www.postgresql.org/docs/17/app-pgdump.html)와
[pg_restore](https://www.postgresql.org/docs/17/app-pgrestore.html)를 따른다.
dump/restore 도구와 두 서버 모두 같은 고정 이미지를 사용하며 메이저 업그레이드 검증은 포함하지 않는다.

## 기록과 후속 범위

암호/해시/세션/행 내용은 로그에 출력하지 않는다. 비교는 메모리에서 수행한다.
백업에는 회원 해시를 포함한 DB 데이터가 들어가므로 전용0700 임시 디렉터리에0600으로 쓰고 종료 시 제거한다.
비공개 JVM 로그는 무시된 backend/build/tmp/db-recovery 아래0600 파일에 남긴다. Git/CI 아티팩트로 올리지 않는다.

이 리허설은 단일 DB의 논리 백업 복원 확인이다. 전역 역할/권한/tablespace, 운영 계정 최소 권한,
외부 암호화 보관과 접근 통제, 일정/보존 기간, WAL/PITR, RPO/RTO, HTTPS/신뢰 프록시,
복원 후 모든 API의 재검증과 전체 A11 수용 검증은 후속 공동 작업이다. 메모리 세션은 복원하지 않고 재로그인한다.
기존 개발/운영 DB로 복원하는 절차와 대상별 승인·복구 판단은 별도로 준비해야 한다.

## 2026-12-27 최신 통합 범위

PR29의 기존 백업·snapshot·복원 runner와8개 회귀는 `85c39b8` 원본 그대로 유지하고, PR25 `275e4b2`의 최신 dev `bdbc49e`·예약/운영·API20·DB 장애 응답 및 안전 진단·D15 명세 정합화를 원본 merge한다. 운영 제한은 분 단위·별도 최대 기간 없음이며 일반 예약의30분·최대3시간·14날짜는 유지한다.

backend CI는 최신 원본의 모든 단계 다음에 기존 복원 검사를 실행한다. 공통 Python47+복원8=55개를 한 번 실행하고 문서/PR경로13개를 유지한다. 앞선 API20 계약 검사는 자체 격리 DB를 사용하며, 이 복원 runner는 별도의 source/target DB에서 기존 snapshot/재로그인/운영 현황/가용성/예약/제약 시나리오를 검사한다. API20 전체를 복원된 target에서 재실행하거나 브라우저를 복원 target에 연결했다고 해석하지 않는다. runner 안의 '미구현' fixture 주석은 최초 작성 당시의 범위 설명이며 현재 서비스의 구현 현황이 아니다.

기존 개발·미리보기·운영 DB로 복원하지 않으며 자동 배포도 수행하지 않는다. 알려진 PR34의 같은 운영자 재확인 후 입력 초안/필터 소실 P2, 사람 승인·실제 dev 병합·전체 운영 수용은 별도로 남는다. 실제 같은 SHA의 최신 결과와 미실행 범위는 [검증 기록](test-results/a12-db-recovery.md)을 따른다.

## D18 연장 원본의 복원 회귀

새 연장 API 연결 후 source에서10~11시 예약을 실제 PATCH로11:30까지 연장하고 원본11시/종료11:30·감사도 백업한다. target 전체 snapshot/새컬럼CHECK 대조 후 로그인/상세 원본·종료, 동일end반복200/시각감사불변, 누적90분요청400 및 가용21슬롯을 확인한다. 새identity 예약은11:30~12:30 인접 구간으로 생성한다. 기존6테이블/5identity·원자실패/롤백·FK/CHECK/GiST·최종ACTIVE2/CANCELLED1·자기정리 검증을 유지한다. 과거22슬롯 기록은 연장 전 fixture의 결과이며 새 실행을 대체하지 않는다. [A07 검증](test-results/reservation-extension-api.md)을 따른다.
