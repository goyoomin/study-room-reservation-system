# A01 설계 결정 기록
상태: **결정안 반영 / PR #1 고유민 승인 확인 / 세부안 양측 동의 전달됨**. 네 세부안의 송원진 동의는 고유민이 전달했다.
원본 작업 배정표: studyroom-team-plan.pdf(21쪽), 기존 초안 커밋: 0e51ee1.
사용자 제공 29개 절의 정책이 PDF/이전 초안보다 우선한다. 제품 구현은 범위 밖이다.

## 주요 선택과 대안
| ID | 결정 | 검토 대안 / 선택 이유 |
|---|---|---|
| D01 | 모듈러 모놀리스·단일 시설·단일 Git 저장소 | MSA/다중 지점은 2인200시간 범위·일관된 트랜잭션에 비해 비용 큼 |
| D02 | Java21/Boot4.1.x, React19/Node24, PG17 | 메이저는 사용자 결정 유지. 안정 패치·BOM/peer 호환 확인 후 A02에서 고정 |
| D03 | 서버 세션/BCrypt/CSRF/동일 출처 | JWT/브라우저 토큰 저장 대신 세션 폐기·권한 제어를 명확히 함 |
| D04 | 독점 룸·30분·최대3시간·14개 날짜 | 좌석 공유/최대4시간·30일 구 초안을 새 정책으로 교체 |
| D05 | 가용성 실시간 계산·생성 시 재검증 | 고정 슬롯 저장은 중복 정책·갱신 정합성 부담, 조회는 확정 아님 |
| D06 | 룸 비관적 잠금 + PG 배타 제약 | 앱 조회만은 동시 INSERT와 회원 다른 룸 충돌 방어 부족. Redis 도입 없이 DB 방어 |
| D07 | 예약/제한 상태 변경·204·감사 이력 | 물리 삭제·기존 예약 자동 취소를 하지 않아 내역 보존 |
| D08 | 권한 변경 시 DB security_version 증가 | 별도 명령은 웹 메모리 세션을 직접 철회할 수 없음. 외부 세션 저장소 추가보다 작은 보완 |
| D09 | 공통 ROOM 잠금·계약·기본 스키마 선행 | A07/A10 때 테이블을 최초 생성하면 A05가 테스트할 데이터 기반 없음 |
| D10 | /api/v1 + OpenAPI3.1 + Problem Details | 구 /api·3.0·단순 Error에서 명확한 버전/계약·오류 표현으로 변경 |
| D11 | 기본7일·최대90일 운영 검색·허용 정렬 | 임의 필드 SQL 정렬을 막고 날짜 구간 겹침 기준을 고정 |
| D12 | A02 최소 CI, A12 배포·전체 검증 확장 | A12까지 검증을 미루지 않고 도입된 기능부터 검증 |

## 보완안과 구현에서 확인할 경계
- **D08**: members에 security_version BIGINT DEFAULT0, 관리 명령은 role 변경과 원자적 증가,
  세션 버전 불일치는 다음 요청에서401·세션 무효화. 요청마다 DB 확인 비용을 측정한다.
  원문에 없는 컬럼으로 양측 동의가 전달된 세부 설계다. 다른 세션 저장 전략을 택하면 대체 계약이 필요하다.
- 마지막 ADMIN 보호: 관리 명령끼리 DB advisory lock으로 직렬화. 단순 count 후 update로는 동시 강등에 취약하다.
- 로그인 제한 세부안: 계정 식별자/IP 조합의 5분 실패5회 후 다음 요청429. 신뢰 프록시/IP 처리·TTL/최대 메모리·
  재시작 한계를 A03에서 검증한다. 분산 공격 전체 방어를 보장한다고 주장하지 않는다.
- 비밀번호 확인은 passwordConfirmation 요청 필드이며 저장하지 않음. UTF-8 72바이트 제한은 JSON Schema maxLength만으로
  보장되지 않아 서버/폼의 사용자 정의 검증과 테스트가 필요하다.
- 예약 시작은 now보다 미래. 제한 최대30일은 720시간으로 구체화. 공백 문자열 이름/사유는 거절.
- 정책 숫자의 중복 하드코딩을 피하려고 기존 룸 상세·가용성 응답에 bookingPolicy/serverNow를 넣는다.
  새 정책 endpoint를 임의로 추가하지 않는다.
- 룸 이름은 trim·소문자 고유 인덱스, API는 DB 정규화 결과를 기준으로 중복409 처리.
- 요청 unknown 필드400, RoomPatch 최소1개·null description으로 비우기 허용. ID/상태 변경은 별도 API만 허용.
- 기본 정책의 테스트 값은 계약 확인용. 제품 UI는 서버 설정을 받아 사용하고 변경 시 명세/계약 검증도 갱신한다.

## 이전 초안과의 차이 보존
| 이전 초안 | 현재 결정안 |
|---|---|
| 최대4시간·30일 예약 | 최대3시간·오늘 포함14개 날짜 |
| 제한은 예약 기간·영업시간 안 | 미래 시작·최대30일·날짜/영업시간 넘김 허용 |
| /api, mine, POST cancel/deactivate | /api/v1, me, DELETE 취소/해제 |
| 반복 취소/해제200+본문 | 정상·반복204, 본문 없음 |
| Room.active/Closure.active boolean | 룸 ACTIVE/INACTIVE, 제한 ACTIVE/RELEASED |
| startsAt/endsAt/attendees | startAt/endAt/attendeeCount; DB start_at/end_at/attendee_count |
| 회원 이름1~50·암호12~64자 | 이름2~50·암호최소12자 및UTF-8 72바이트이하 |
| 룸 이름최대100·위치없음 | 룸 이름최대50·위치필수·정규화이름고유 |
| 룸 잠금 위주·회원 교차 룸 정책 없음 | 룸 잠금+룸/회원/제한 배타 제약 |
| 단순 Error, 운영 검색 단일 날짜·고정 정렬 | RFC9457, 날짜범위·기본7/최대90일·허용 정렬 |
| audit 없음, 권한 변경 철회 설계 없음 | audit_logs 및 security_version 보완안 |

## 원문 반영 위치 (절 번호)
| 사용자 결정사항 | 공통 기준 문서 |
|---|---|
| 1~3 목적·스택·구조 | requirements §1, architecture |
| 4~7 권한·회원·룸·상태 | requirements §2~4, api, erd |
| 8~12 시간·예약·제한·가용성 | requirements §5~8, api, erd |
| 13~18 현황·보안·동시성·DB·API·오류 | requirements §9~11, api, erd |
| 19~21 화면·경로·migration | requirements §12~13, architecture, collaboration |
| 22~24 브랜치·담당·CI | collaboration |
| 25 테스트 | test-plan |
| 26 AI·로컬 지침 | collaboration, .gitignore (지침 본문은 로컬만) |
| 27~29 제외·현재작업·범위 | requirements §12~13, a01-review, TASK_BRIEF |

## 상태·진행 조건
정책 제공자는 송원진. 공동 설계 승인 기록은 [a01-review.md](a01-review.md)에 실제 리뷰 후만 작성한다.
A01 문서 정합성 검증은 수행하되 앱 빌드/DB/브라우저·CI/배포 검증은 아직 미실행이다.
추가 보안·감사·DB 공통 작업 때문에 예상 시간을 다시 확인하되 원래 A01~A13 역할과 각100시간 계획은 유지한다.

## PR #1 리뷰 반영 및 공동 확인 상태
[고유민 의견](https://github.com/goyoomin/study-room-reservation-system/pull/1#pullrequestreview-6170839815) 이후
[고유민 PR 승인](https://github.com/goyoomin/study-room-reservation-system/pull/1#pullrequestreview-6171338371)이 등록됐고 PR은 병합됐다. 로컬 초안과의 필드 충돌을 해소하도록 passwordConfirmation으로 통일했다. 아래 네 세부안은 고유민이 양측 동의를 전달했으며 PR 승인과 구분해 기록한다.

| 확인 항목 | 상태·구분 |
|---|---|
| 예약 신청 인원 정원초과409 | 양측 동의 전달된 세부 계약. 기존 결정인 정원축소409와 별도 |
| 제한 startAt > 서버now | 양측 동의 전달된 경계 해석. 과거 불가를 엄격한 미래로 구체화 |
| 제한 최대30일=경과720시간 | 양측 동의 전달된 해석. 예약14개날짜·영업시간 제한은 적용하지 않음 |
| D08 security_version/다음요청철회/진행중요청소급제외 | 양측 동의 전달된 세부 설계 |
| 마지막ADMIN 보호·명령 직렬화 | 관리 명령 직렬화에 양측 동의 전달 |

A01 문서/PR경로 검사 CI 추가는 이번 리뷰 반영 범위다. A02 제품코드·제품테스트는 추가하지 않는다.
