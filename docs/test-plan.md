# StudyRoom A01 테스트 계획·수용 조건

> 최신 통합 기준은 A10 `ab28dc9`의 분 단위·최대 기간 미설정(D15)이다. 아래 초기 통합의30분/30일 유지·정책 확대 후속 표기는 새 커밋 수신 전의 이력이며, 이후 최신 검증 절이 현재 상태를 설명한다.
A01 결정안 반영 / 네 세부안 양측 동의 전달, 최종 문서 PR 리뷰 대기. **이 문서는 실행 계획이며 아래 제품 테스트는 아직 미실행이다.**
A01 문서 검사 실제 결과는 [test-results/a01-design.md](test-results/a01-design.md)에 따로 남긴다.

## 층위·도구
- 단위: JUnit/Mockito, 시간 Clock 고정, 정책·정규화·상태 전이.
- 서버 API: Spring Boot Test/MockMvc. 인증/권한/CSRF/Problem/세션·입력 검증.
- DB 통합: Testcontainers 실제 PostgreSQL17, Flyway·배타 제약·JPA validate·트랜잭션.
- 화면: Vitest/React Testing Library, 서버 오류·Query 캐시·폼 검증.
- E2E: Playwright + 실제 서버/PG, 핵심 흐름·반응형·키보드.
- 운영: 깨끗한 Docker Compose 기동·HTTPS/쿠키·복구 smoke test.
각 주 담당자는 구현/자체 테스트, 다른 팀원은 리뷰·수동/교차 확인. A11 공동 회귀에서 다시 확인한다.

## 인증·계정·권한 (A03 + 각 기능)
| ID | 시나리오 | 기대 |
|---|---|---|
| AU01 | 익명 룸/상세/가용성 | 200, 개인정보 없음 |
| AU02 | 익명 예약 생성(유효 CSRF), USER의 운영 API | 401 / 403 |
| AU03 | 타인 예약 상세/취소, ADMIN의 타인 취소 | 모두404, 존재 여부 미노출 |
| AU04 | 없는 이메일/잘못된 암호 | 동일401 메시지·불필요 계정 존재 정보 없음 |
| AU05 | 로그인·로그아웃·30분 idle | ID 회전·로그아웃204/세션폐기·만료401 |
| AU06 | CSRF 없는 모든 변경 요청 | 403 CSRF_INVALID, 가입/로그인/로그아웃·PATCH·DELETE 포함 |
| AU07 | 로그인/로그아웃 후 토큰 갱신 | 새 토큰으로 정상, 옛 토큰 정책 검증 |
| AU08 | 이메일 trim/case 중복·동시 가입 | 한 계정만 생성, 나머지409 EMAIL_ALREADY_EXISTS |
| AU09 | 이름 경계·암호최소12·UTF-8 72바이트·passwordConfirmation 불일치·role 삽입 | 잘못된 입력400, 확인값 미저장, 평문/해시 응답·로그 미노출 |
| AU10 | 최초 ADMIN 반복 초기화·마지막 ADMIN 동시 강등 | 반복 초기화 거절·마지막 ADMIN 유지 |
| AU11 | 별도 명령으로 권한 변경(D08) | 버전 원자 변경, 기존 세션 다음 요청401·새 로그인 새 권한 |
| AU12 | 로그인 제한 5분 실패5회 후 다음 요청, TTL/IP 위조/비존재계정 | 429+Retry-After, 창 만료 후 해제, 신뢰프록시만 사용 |

인증 테스트는 CSRF 필터가 먼저403을 낼 수 있으므로 인증과 CSRF를 각각 충족/위반하는 조건을 명확히 분리한다.
존재 여부를 숨기는404는 세션 인증과 요청 무결성(CSRF)이 통과한 뒤의 리소스 판정 기준이다.

## 시간·룸·예약 (A04~A09)
| ID | 시나리오 | 기대 |
|---|---|---|
| BK01 | 30분/180분·영업09/22시 경계, 인접 구간 | 유효 요청201, 인접 허용 |
| BK02 | 0/음수/30분미만/180분초과·15분 경계·초값 | 400 INVALID_RESERVATION_TIME |
| BK03 | 과거/now 동일·다음날 종료·영업외·역전 | 400 |
| BK04 | 서울 오늘/13일뒤/14일뒤, UTC 날짜 경계 | 앞둘 유효·마지막400, 서울 기준 계산 |
| BK05 | 인원0/101·룸정원 초과 | 전자는400, 정원초과409 ROOM_CAPACITY_EXCEEDED |
| BK06 | 동일 룸/동일 회원 다른 룸 겹침·다른회원다른룸 | 각각409/409/201 |
| BK07 | 취소·반복취소·시작후취소·취소후재예약 | 204/204/409/201, 상태·취소자·시각 검증 |
| BK08 | 종료 ACTIVE 표시 | DB상태 유지, 화면 '종료', 방문완료 주장 없음 |
| BK09 | 룸 비활성/재활성·정원 축소·정규화이름 중복 | 신규예약409·공개404, 내역보존/복구, 충돌409 |
| BK10 | 비활성 룸 내 예약 roomName | 이름 표시·시작전 취소 허용 |
| BK11 | 설정 기반 bookingPolicy·캐시 갱신 | 화면 숫자 중복 하드코딩 없음, 생성/취소/제한후 재조회 |

## 제한·운영 현황·감사 (A06/A09/A10)
| ID | 시나리오 | 기대 |
|---|---|---|
| OP01 | 1분·30일 초과 제한·여러날/영업외 포함 | 유효 등록201, 예약14일범위 강제하지 않음 |
| OP02 | 과거·현재 시작, 종료 역전·동일, 빈 사유, 초·소수초 포함 | 400, 잘못된 제한 없음 |
| OP03 | 활성예약/활성제한 겹침·비활성룸 신규제한 | 409 CLOSURE_CONFLICT / ROOM_INACTIVE |
| OP04 | 정상/반복 해제·비활성룸 제한 조회/해제 | 204·본문없음·RELEASED/해제자/시각 보존 |
| OP05 | 기본7일·90일/91일·한쪽날짜·역전·자정경계 겹침검색 | 정상200 / 잘못된범위400, 양끝 포함 |
| OP06 | 정렬3종·ID보조·page0/size20·최대100·임의정렬 | 정해진 순서, 범위 밖400 |
| OP07 | 예약자이름·룸이름 표시·기본이메일제외 | 관리자 전용 DTO, 비밀값 없음 |
| OP08 | 룸/상태/제한/권한 변경 감사·실패롤백 | 성공과 감사 원자적, 비밀값 미기록 |

## 동시성 필수 (A07 공통 계약, A08/A10, A11)
Testcontainers PG17, 서로 다른 연결/트랜잭션, barrier/latch로 실제 경합을 만든다.
테스트 자체의 단일 @Transactional 안에서 순차 실행하거나 H2로 대체하지 않는다.
| ID | 경쟁 요청 | 검증 |
|---|---|---|
| CC01 | 같은 룸 2건·10건 | 201 정확히1, 나머지409, 최종 ACTIVE1 |
| CC02 | 다른 회원/다른 룸 | 모두201, 불필요 전역 직렬화 없음 |
| CC03 | 같은 회원/다른 룸 같은 시간 | 201 하나·409 MEMBER_RESERVATION_CONFLICT, 최종 겹침0 |
| CC04 | 예약생성 vs 제한등록 | 먼저 확정한 상태 보존, 둘이 겹쳐 ACTIVE가 될 수 없음 |
| CC05 | 예약생성 vs 룸비활성 | 비활성이 먼저면 생성거절, 예약이 먼저면 기존예약보존 |
| CC06 | 예약생성 vs 정원축소 | 최종 진행/미래 ACTIVE 인원<=룸 정원 |
| CC07 | 예약취소 vs 신규예약 | 취소 commit 이후 재예약 허용, 어떤 순서든 활성겹침0 |
| CC08 | 예약취소 vs 제한등록 | 취소이전 제한거절 또는 취소후 제한허용, 활성충돌0 |
| CC09 | 제한 동시 중복·해제후 생성·취소후 생성 | 배타/룸잠금·상태 전이 일치 |
| CC10 | flush/commit 제약위반·중간오류 | 409구분, 예약/감사 원자롤백, 부분저장·거짓201 없음 |
| CC11 | 잠금타임아웃·데드락 | 503, 의미적충돌과 별도기록·민감상세없음 |
| CC12 | 같은회원 동시취소/다른룸생성·경합 반복 | 취소된 기록 제외, DB회원배타제약 최종상태 확인 |

HTTP응답·최종 DB·실패원인 모두 검사, 여러 번 반복. 503을409 테스트 성공으로 세지 않는다.
직접 SQL 제약 검증은 예약/제한 교차테이블 보호까지 보장하지 않으므로 앱 잠금 경로도 함께 검사한다.

## 화면·배포·CI (A11/A12)
- 로그인→룸→시간→예약결과→내예약상세→취소, ADMIN 룸등록/수정/상태·검색/페이지·제한등록/해제.
- 모바일/데스크톱·키보드·라벨·색상외상태·로딩·빈결과·에러·재시도·중복클릭·취소확인.
- 깨끗한 DB Flyway·업그레이드·ddl-auto validate·Docker smoke·HTTPS쿠키·원복 절차.
- backend-test/frontend-check/integration-test/source-policy의 실제 실행과 차단을 시험.
  경로조건으로 skipped인 상태를 기능검증 통과로 기록하지 않는다.

## 기록·완료 규칙
명령/환경/커밋SHA/UTC시각/실행자/실제PASS·FAIL·NOT RUN·BLOCKED/로그·화면증거/미실행이유/위험을 기록한다.
민감정보·실제 개인정보 대신 가상 데이터 사용. 핵심 검증 실패·미확인이면 병합 보류.
관련 변경 후 재실행·상대 리뷰·최신 dev 반영 재검증, 수정 후 재승인. 자동검증은 사람 승인을 대체하지 않는다.

## A01 문서 검사와 제품 검증의 구분
현재 A01은 a01-docs/source-policy를 실행한다. 재현 명령:
```sh
python -m pip install -r scripts/requirements-docs.txt
python scripts/validate_docs.py
python -m unittest discover -s scripts/tests -v
python scripts/check_pr_source.py <PR-이벤트-JSON-경로>
```
위 검사는 API명세·요청예제·문서링크와 PR경로만 검증한다. AU/BK/OP/CC 제품 시나리오는 여전히 NOT RUN이다.
계약 검사에서 passwordConfirmation 정상 요청을 허용하고 이전 필드만 보낸 요청은 거절한다.
A01 당시 예약 정원초과409·제한 시작시각·720시간·D08의 세부안에 양측 동의가 전달됐다. 제한 최대720시간은 2026-12-25 변경안으로 대체되며 변경안은 PR 재검토 대기다. A01 당시 제품 경계 테스트는 실행하지 않았다.
A02에서 backend/frontend 빌드·테스트, 실제 DB/E2E가 준비되면 integration-test, A12에서 배포·복구 검증으로 확장한다.


## 2026-12-24 CC05·CC06 실행 상태

위 A01 표와 NOT RUN 표기는 설계 당시의 계획이다. 현재 CC05/CC06은
[`ReservationRoomAdminRaceTest`](../backend/src/test/java/com/studyroom/reservation/create/ReservationRoomAdminRaceTest.java)에서
실제 USER/ADMIN HTTP 두 요청·Testcontainers PostgreSQL·서로 다른 트랜잭션으로 실행했다.
비활성화/정원 축소 각각의 선행 순서2종을3회씩 반복해12회를 검증한다. 제어 연결의 advisory gate와 `pg_blocking_pids`로 선행 쓰기 및 후행 룸 SELECT 잠금의 대기를 관찰한다.
HTTP201/200/409·정확한 오류 코드·commit 후 예약/룸/감사 로그를 검사하며, 공통 잠금 제거 변형의 기대 실패도 확인한다.
구체적인 성공/실패·시각·명령은 [A07 검증 기록](test-results/a07-reservation-create.md)의 같은 날짜 CC05·CC06 절을 따른다.
다른 CC 항목과 운영 수용 전체가 완료됐다는 의미는 아니며 상대 검토·승인은 대기한다.


## 2026-12-25 CC04 예약 생성·운영 제한 정식 통합 회귀

[`ReservationClosureRaceHttpTest`](../backend/src/test/java/com/studyroom/reservation/create/ReservationClosureRaceHttpTest.java)는 A07 PR21 `5479848`과 A10 PR34 `26c7c970`을 원본 이력으로 포함한 개인 통합 브랜치에서 실행한다. 실제 USER/ADMIN 로그인·세션·CSRF·HTTP 요청과 별도 PostgreSQL 트랜잭션을 사용한다.
예약 INSERT 또는 제한 INSERT에 테스트 전용 transaction advisory gate를 걸고 제어 연결→선행 쓰기→후행 룸 SELECT 잠금의 세 PID와 쿼리를 관찰한다. 두 요청이 대기하는 것을 확인한 뒤 gate를 해제한다. 단순 FK/INSERT 대기·순차 호출을 공통 룸 잠금 증거로 세지 않는다.
예약 선행 시 예약201/제한409 CLOSURE_CONFLICT, 제한 선행 시 제한201/예약409 RESERVATION_CONFLICT를 각각3회 검사한다. 최종 ACTIVE 교차 겹침0·저장된 구간·인원·소유자·감사·룸 행 불변을 함께 확인한다. 공통 잠금 제거 변형의 의도한 실패와 원본 복구도 검증한다.
6회 및 기대 실패의 실제 명령·시각·소스와 후속 회귀 결과는 [A07 검증 기록](test-results/a07-reservation-create.md)의2026-12-25 절에 기록한다. 이 통합 브랜치의 자동 검증은 두 원본 PR의 사람 승인이나 실제 dev 병합을 대신하지 않는다.


### CC04의 D15 정책 반영

최신 A10 `ab28dc9` 통합 후 경합 구간은 예약10:00~11:00/제한10:05~10:06으로 변경했다. 새로운1분 정책에서도 각각의 선행 순서3회·정확한201/409·최종 교차 겹침0·감사를 검증한다. 운영 제한의1분/장기/초·소수초/가용성 경계는 원본 A10 테스트와 함께 실행하고 일반 예약40개 시간 정책 회귀도 유지한다. 이전30분/30일 정책을 최신 완료 기준으로 사용하지 않는다.


### A09·A10 화면 간 가용성 갱신 회귀

`frontend/e2e/z-admin-closures.spec.ts`의 실제 등록·해제 검사는 PC·모바일에서 동일 QueryClient의 가용성을 먼저 조회하고 운영 현황 메뉴를 거쳐1분 제한을 등록한다. 겹치는30분 슬롯 차단·인접 슬롯 허용, 해제 후 기존 슬롯 복원을 확인한다. 재로딩·새 브라우저 컨텍스트·서버 응답 모의를 사용하지 않는다. ADMIN 메뉴의 일반 화면/운영 현황 진입2개 단위 회귀 및 기존 USER/ADMIN 예약 이동 시나리오를 함께 유지한다. 실행 상태·한계는 [A09 최신 검증 기록](test-results/stitch-admin-reservations.md)에 기록한다.


### A09 세션 재확인·운영 제한 캐시 수용 회귀 (2026-12-26)

- 30초 ADMIN/예약 캐시가 있어도 진입·탭 복귀의 서버 확인 전 목록·상세·검색을 표시하거나 오래된 개인 목록을 독립 재요청하지 않는다. 확인 대기·오류·offline paused를 포함한다.
- 확인된 로그아웃/USER/다른 ADMIN은 이전 데이터를 제거하고 확인된 계정만 조회한다. 동일 ADMIN은 작성 중 조건과 적용된 검색을 보존하며 이전 상세는 자동 복원하지 않는다.
- 화면 밖 `auth/me` 회원/권한 변경은 `admin-closures` 캐시와 진행 요청을 취소·삭제한다. 늦은 응답 복원 금지·새 로그인 캐시 보호·동일 계정의 정상 캐시 보존·공개 가용성 캐시 보존을 함께 검사한다.
- 실제 Playwright는 공유 BrowserContext의 다른 탭에서 정상 CSRF 로그아웃 후 원래 탭의 서버401·개인정보/상세/검색 제거를 PC·모바일에서 확인한다. 기존 권한 회수 검사도 전체 새로고침을 사용하는 대신 SPA 재진입으로 확인한다.
- 헤드리스의 두 페이지가 모두 visible임을 별도로 확인했으므로 복귀 `visibilitychange`는 명시적으로 전달한다. 이 자동화는 실제 공유 쿠키/서버 응답을 사용하되 물리 Windows 탭·학교 SSO 수동 검증을 대신하지 않는다. 실제 결과와 미실행 사유는 [A09 최신 검증 기록](test-results/stitch-admin-reservations.md)에 구분한다.


## 2026-12-26 CC07·CC12 취소·생성 HTTP 경합

[`ReservationCancellationRaceHttpTest`](../backend/src/test/java/com/studyroom/reservation/create/ReservationCancellationRaceHttpTest.java)는 실제 로그인·세션·CSRF·생성 POST와 취소 DELETE, Testcontainers PostgreSQL의 서로 다른 연결/트랜잭션을 사용한다. 각 경우를3회 반복한다.

| 구분 | 겹쳐 실행하는 구간 | 수용 조건 |
|---|---|---|
| CC07 취소 선행 | 취소 UPDATE가 테스트 gate에서 대기하는 동안 다른 회원의 같은 룸 생성이 제품 룸 잠금에서 대기 | 취소204 후 생성201 |
| CC07 생성 선행 | 제어 연결의 룸 잠금 뒤 생성→취소 순으로 실제 SELECT 잠금 대기열 형성 | 생성409 RESERVATION_CONFLICT·취소204, 취소 후 재시도201 |
| CC12 취소 미커밋 | 같은 회원의 취소 UPDATE를 멈추고 다른 룸에 생성 요청 | 미커밋 ACTIVE로409 MEMBER_RESERVATION_CONFLICT, 취소204 후 재시도201 |
| CC12 취소 커밋 후 재검증 | 회원 행의 제어 잠금 뒤 생성 요청 대기 중 원래 룸 취소 커밋 | 취소204, 생성의 회원 잠금 해제 후201 |

제어 연결/제품 요청의 `pg_blocking_pids`와 실제 UPDATE 또는 룸/회원 SELECT FOR UPDATE를 관찰한다. 단순한 시작 시각·대기 요청 수·임의 sleep으로 선행 순서를 추정하지 않는다. 다른 룸 경합에서는 취소 미커밋 중409도 READ COMMITTED의 정상 결과다. 취소가 생성과 항상 같은 회원 잠금을 공유한다고 가정하지 않는다.

각 최종 상태는 취소된 원본1건과 신규 ACTIVE1건이다. 정확한 HTTP/Problem 코드, 취소 주체·시각, 신규 ID·소유자·룸·인원·구간, 취소/신규 상세 조회, 반복 취소204와 ACTIVE 보존, 룸 또는 회원의 ACTIVE 겹침0을 검사한다. 503은 충돌 검증 성공으로 세지 않는다. gate는 이 테스트 전용 DB에서만 설치·해제하며 서비스/미리보기 DB를 사용하지 않는다.

로컬 실행·변형 검증·원본 복구·관련 회귀 및 최종 CI의 실제 결과는 [A07 검증 기록](test-results/a07-reservation-create.md)의 같은 날짜 절을 따른다. 이는 CC07/CC12의 명시한 경우를 보강하며 전체 CC·운영 수용 또는 사람 승인의 완료 선언은 아니다.
