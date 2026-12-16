# A11-1 API 응답 계약 회귀

송원진 담당 API 통합 회귀의 사전 기반이다. 현재 구현한10개 API의 실제 응답을
[OpenAPI 명세](api.yaml)와 대조한다. A06/A08/A10 연결 및 선행 PR의 실제 병합 후 전체 A11 수용 검증을 수행한다.

## 범위와 실패 기준

인증5개, 룸 목록/상세/가용성3개, 예약 생성1개, 운영자 예약 조회1개 operation을 검사한다.
나머지10개 operation은 NOT_IMPLEMENTED로 출력한다. operation 범위20개가 달라지면 검증 범위를 검토해야 한다.
미구현 API를 요청하지 않은 상태로 통과했다고 기록하지 않는다.

검사기는 실제 HTTP 상태·Content-Type·본문을 해당 operation/status의 응답 스키마에 연결한다.
리다이렉트를 따라가지 않으며 원래3xx는 그 응답 상태로 실패시킨다. 준비 검사도 같은 정책을 사용한다.
JSON Schema 2020-12와 format 검사를 사용하며 내부 참조만 허용한다.
[RFC8259의 숫자·인코딩 규칙](https://www.rfc-editor.org/rfc/rfc8259.html)에 따라 UTF-8 응답과 표준 JSON 숫자를 검사하고 NaN/Infinity·UTF-16 본문을 거절한다.
문자열 BIGINT·오프셋이 있는 시각·nullable·필수/추가 필드·페이지 구조를 원래 명세로 검증한다.
오류 코드는 operation의 x-error-codes와 코드별 HTTP 상태를 함께 확인한다.
204는 본문이 없어야 하며, 제공된 응답 헤더도 선언된 스키마를 따른다.
검증 실패는 응답 본문이나 jsonschema의 값 포함 메시지를 로그에 출력하지 않는다.

## 실행

저장소 루트에서 기존 고정 Python 검사 도구를 설치한다.

~~~sh
python3 -m pip install -r scripts/requirements-docs.txt
python3 -m unittest discover -s backend/scripts/tests -v
./backend/gradlew -p backend clean test bootJar --no-daemon --console plain
python3 backend/scripts/verify_api_contract.py
~~~

실제 검사는 Docker Server와 Java21을 필요로 한다.
Compose에 고정된 PostgreSQL 이미지/로그 설정을 사용하되 새 UUID 컨테이너·임의 암호·동적 loopback 포트만 생성한다.
호스트 JAR를 별도 프로세스로 실행하고 별도의 관리 JVM으로 가상 운영자를 생성한다.
프론트/브라우저를 실행하지 않는 API 검사이며 기존 Playwright 회귀는 별도 CI에서 유지한다.
SIGTERM을 받으면 finally로 자기 서버/컨테이너를 정리한다. SIGKILL·Docker 데몬 장애처럼 정리가 불가능한 경우까지 보장하지 않는다.
검사 로그의 격리 컨테이너 UUID를 기준으로 소유 자원만 확인하며 기존 개발/미리보기 자원을 정리하지 않는다.

성공하면 실제 응답 검사 건수와 operation10개, 예약 최종 DB 상태, 미구현 operation10개,
자기 임시 서버/컨테이너·익명 볼륨 정리 결과를 출력한다.
같은 API의 CSRF 갱신 요청 등도 실제 응답 검사 건수에 포함하므로 이 수를 독립 테스트 개수로 해석하지 않는다.
민감 환경변수와 외부 Spring/DB/Java 옵션은 검사 실행 환경에서 제거하고 필요한 가상 값만 다시 공급한다.
서버 로그는 무시된 backend/build/tmp/api-contract 아래0600 파일에 기록한다.

## 실제 시나리오

- 빈 룸 목록, 큰 문자열ID 룸 등록 fixture 후 목록/상세, 없는 룸404·잘못된 페이지400.
- 익명 me/예약/운영 조회401, CSRF 없는 가입403, USER 운영 조회403.
- 가입201·중복409·로그인 실패401/성공200·회원 조회200.
- 가용성26슬롯, 예약201·같은 시간409·잘못된 시간400, 가용성24슬롯.
- 운영자 예약 검색/큰ID/페이지·빈 페이지의 total 유지, 잘못된 검색400·기본 이메일 미노출.
- 로그아웃204·이후401, 동일 키 로그인5회 실패 후429와 Retry-After.
- DB 중지 후 공개 룸 조회503. 실패/중복 요청을 포함한 최종 예약 ACTIVE1·동일 회원 소유1.

캐시·예약 취소·룸 운영/제한 쓰기·화면 UX·전체 동시성 검사를 이 검사로 대신하지 않는다.
서비스 정책·권한·DB/Flyway를 변경하지 않으며 실제 명세 불일치는 원인을 확인한 뒤 최소 보완한다.

## CI와 검증 기록

backend-test가 기존 requirements-docs.txt의 고정 도구를 재사용해 단위 검사와 실제 API 검사를 실행한다.
기존 필수 job명5개와 통합/프론트 검사, 최소 권한, 경로/조건으로 검사를 건너뛰지 않는 정책을 유지한다.
최초 착수 때 로컬 Docker가 중단되어 로컬 단위/문서/JAR 빌드와 원격 실제 API 실행을 구분한다.
실행 SHA·환경·명령·시각·실패·미실행 및 결과는 [기록](test-results/a11-api-contract.md)에 남긴다.
