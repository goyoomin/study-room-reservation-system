# StudyRoom — A01 데이터 모델·무결성 계약
A01 결정안 반영 / 네 세부안 양측 동의 전달, 최종 문서 PR 리뷰 대기. 아래 SQL은 **설계 예시**이며 Flyway 파일 생성·DB 적용은 하지 않았다.
[요구사항](requirements.md) · [API](api.yaml) · [설계 결정](decisions.md).

## Mermaid ERD
```mermaid
erDiagram
    members ||--o{ reservations : books
    members o|--o{ reservations : cancels
    rooms ||--o{ reservations : receives
    rooms ||--o{ closures : blocks
    members ||--o{ closures : creates
    members o|--o{ closures : releases
    members o|--o{ audit_logs : acts
    members {
        bigint id PK
        varchar email UK
        varchar password_hash
        varchar name
        varchar role
        bigint security_version
        timestamptz created_at
        timestamptz updated_at
    }
    rooms {
        bigint id PK
        varchar name
        varchar location
        integer capacity
        varchar description
        varchar status
        timestamptz created_at
        timestamptz updated_at
    }
    reservations {
        bigint id PK
        bigint member_id FK
        bigint room_id FK
        timestamptz start_at
        timestamptz end_at
        timestamptz original_end_at "NULL은 미연장"
        integer attendee_count
        varchar status
        timestamptz created_at
        timestamptz updated_at
        timestamptz cancelled_at
        bigint cancelled_by FK
    }
    closures {
        bigint id PK
        bigint room_id FK
        bigint created_by FK
        bigint released_by FK
        timestamptz start_at
        timestamptz end_at
        varchar reason
        varchar status
        timestamptz created_at
        timestamptz updated_at
        timestamptz released_at
    }
    audit_logs {
        bigint id PK
        bigint actor_id FK
        varchar actor_type
        varchar action
        varchar resource_type
        bigint resource_id
        timestamptz occurred_at
        jsonb changes
    }
```

## 자료형·NULL·정규화
모든 PK: BIGINT GENERATED AS IDENTITY, API는 양의 정수 문자열. 모든 FK는 BIGINT.
아래 선택값을 제외하고 전부 NOT NULL, 모든 시각 TIMESTAMPTZ. 생성/수정 시각은 서버에서 기록한다.

| 테이블 | 자료형·제약 |
|---|---|
| members | email VARCHAR(254) UNIQUE·trim/lower 정규화; password_hash VARCHAR(255); name VARCHAR(50), 길이2~50; role VARCHAR(20) USER/ADMIN; created_at/updated_at |
| rooms | name VARCHAR(50) 길이1~50·trim 저장; location VARCHAR(100) 길이1~100; capacity INTEGER1~100; description VARCHAR(1000) NULL 가능; status VARCHAR(20) ACTIVE/INACTIVE; created_at/updated_at |
| reservations | member_id/room_id FK; start_at/end_at; attendee_count INTEGER1~100; status VARCHAR(20) ACTIVE/CANCELLED; created_at/updated_at; cancelled_at/cancelled_by FK 및 original_end_at은 NULL 가능 |
| closures | room_id/created_by FK; start_at/end_at; reason VARCHAR(200) 길이1~200; status VARCHAR(20) ACTIVE/RELEASED; created_at/updated_at; released_at/released_by FK는 NULL 가능 |
| audit_logs | actor_id FK는 최초 SYSTEM 작업만 NULL 가능; actor_type VARCHAR(20) MEMBER/SYSTEM; action VARCHAR(50); resource_type VARCHAR(30); resource_id BIGINT; occurred_at; changes JSONB (민감정보 제외) |

members의 추가 `security_version BIGINT NOT NULL DEFAULT 0 CHECK >=0`는 원문 필드 외 양측 동의가 전달된 **세부 설계(D08)**.
역할 변경 명령과 웹 서버의 세션 철회를 일관되게 연결한다. 고유민이 양측 동의를 전달했다.
이메일은 CHECK(email=lower(studyroom_trim_whitespace(email)))와 UNIQUE로 정규화를 강제한다.
룸 이름은 UNIQUE INDEX ON rooms(lower(studyroom_trim_whitespace(name)))와 경계 공백 없는 저장값 CHECK를 사용한다.
비활성 룸도 이름을 재사용하지 않는다. 함수는 [요구사항의 경계 공백 기준](requirements.md#문자열-경계-공백) 25자만 처리한다.
따라서 trim/영문 대소문자 차이로 중복 등록·수정하면 409 ROOM_NAME_DUPLICATED.
이것은 A02 V004의 보완 기준이며 V001~V003의 btrim 기반 원본 파일은 수정하지 않는다.
회원 이름·룸 위치·제한 사유의 최소 길이도 같은 함수로 공백만 있는 값을 거절한다.

## CHECK·FK·상태 불변식
- start_at < end_at, 문자열 길이·유효 상태·양의 정원/인원 CHECK.
- ACTIVE 예약: cancelled_at/cancelled_by 모두 NULL. CANCELLED 예약: 둘 다 NOT NULL,
  cancelled_by=member_id. 취소 권한과 당시 시각은 서비스에서도 재검증한다.
- ACTIVE 제한: released_at/released_by 모두 NULL. RELEASED 제한: 둘 다 NOT NULL.
- FK는 명시적 RESTRICT/NO ACTION, 예약·회원·룸·운영 이력 자동 연쇄 삭제 금지.
- 예약 시간의 현재 시각/룸 정원/영업시간은 다른 행·설정과 관련되므로 서비스 트랜잭션에서 검증한다.
  now() 기반 CHECK를 정적인 무결성 제약으로 오인하지 않는다.
- audit resource_type/resource_id는 다형적 대상을 가리켜 단일 FK로 강제하지 않는다. 타입·존재는 작성 서비스 검증.
  MEMBER 작업 actor_id 필수, SYSTEM은 최초 초기화 같은 실제 시스템 작업만 허용한다.
- 변경 감사는 같은 트랜잭션에서 성공한 변경만 기록한다. 실패/로그인 제한은 민감정보 없는 별도 보안 로그.
  changes는 허용 필드(name/location/capacity/status/reason 등)만 포함하고 암호·해시·세션·토큰·실제 개인정보 제외.

## API DTO 매핑
| DB | API |
|---|---|
| start_at / end_at | startAt / endAt |
| attendee_count | attendeeCount |
| member_id / room_id | memberId / roomId (문자열) |
| cancelled_at / cancelled_by | cancelledAt / cancelledBy |
| created_by / released_by / released_at | createdBy / releasedBy / releasedAt |
| created_at / updated_at | createdAt / updatedAt |

내 예약에는 현재 roomName을 포함한다. 운영자 예약 전용 DTO에 memberName을 추가하고 기본 이메일 제외.
Entity/hash/security_version/세션 정보를 직접 응답하지 않는다. CSRF API의 의도된 토큰만 별도 허용.

## PostgreSQL 배타 제약 (설계 예시)
PostgreSQL17의 [범위 타입](https://www.postgresql.org/docs/17/rangetypes.html)과
[btree_gist](https://www.postgresql.org/docs/17/btree-gist.html)를 사용한다. BIGINT 동등 비교와 tstzrange 겹침을 결합한다.
```sql
CREATE EXTENSION IF NOT EXISTS btree_gist;
-- 실제 Flyway 순번/테이블 생성 후 아래 제약을 적용할 계획이다.
ALTER TABLE reservations ADD CONSTRAINT reservations_room_active_no_overlap
  EXCLUDE USING gist
  (room_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&)
  WHERE (status = 'ACTIVE');
ALTER TABLE reservations ADD CONSTRAINT reservations_member_active_no_overlap
  EXCLUDE USING gist
  (member_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&)
  WHERE (status = 'ACTIVE');
ALTER TABLE closures ADD CONSTRAINT closures_room_active_no_overlap
  EXCLUDE USING gist
  (room_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&)
  WHERE (status = 'ACTIVE');
```
같은 룸·회원의 인접 구간은 허용하고 겹침만 차단한다. 범위 컬럼을 중복 저장하지 않고 표현식으로 사용한다.
다른 테이블인 예약/제한 간에는 이 제약만으로 충돌을 막을 수 없어 아래 공통 잠금을 반드시 함께 쓴다.

## 공통 잠금·트랜잭션 규약
READ COMMITTED, @Transactional, 룸은 PESSIMISTIC_WRITE(SELECT FOR UPDATE).
기본 순서: ROOM → 필요한 예약/제한 행. 한 트랜잭션은 한 룸만 변경한다.
- 생성: 인증/입력 검증 → 트랜잭션 → 룸 잠금 → 최신 active/정원/시각 확인 →
  룸 예약/제한 겹침 → 회원 다른 룸의 ACTIVE 겹침 → INSERT/flush → DB 제약 확인 → commit.
- 취소: 본인 대상의 room_id 확인 → 룸 잠금 → 예약 재조회 → 소유자/상태/시각 → 상태·취소자·시각 변경.
- 제한 등록: 룸 잠금 → ACTIVE 룸/시각·기간·단위/예약·제한 겹침 확인 → INSERT·감사.
- 제한 해제: 룸 잠금 → 제한 재조회 → RELEASED/해제자/시각·감사. 반복 요청은 204.
- 룸 상태/정원 변경: 룸 잠금 → 최신 예약 확인 → 변경·감사. 기존 예약/제한은 보존.

별도 조회문은 잠금을 얻은 뒤 READ COMMITTED의 최신 커밋 데이터를 읽는다. 가용성 결과를 재사용하지 않는다.
동일 회원이 다른 룸에 동시에 생성하면 룸 잠금만으로는 직렬화되지 않는다. 회원 배타 제약이 최종 방어선이다.
A07-3 생성은 룸 다음에 회원 행도 잠가 동일 회원의 다른 룸 요청을 직렬화한다. 배타 제약은 그대로 유지하며
역순 회원→룸 잠금을 도입하지 않는다. [생성 계약](reservation-create.md)과 [선택 이유](decisions.md)를 따른다.
사전 조회가 모두 통과해도 INSERT/flush/commit에서 제약 위반이 날 수 있으므로 트랜잭션 **바깥 경계**에서
SQLSTATE23P01과 내부 제약을 구별해 409 RESERVATION_CONFLICT / MEMBER_RESERVATION_CONFLICT /
CLOSURE_CONFLICT로 매핑한다. 실패한 트랜잭션 안에서 쿼리를 계속하거나 201을 먼저 보내지 않는다.

잠금 타임아웃·데드락은 503 SERVICE_TEMPORARILY_UNAVAILABLE, 상세 SQL/제약명 미노출.
자동 무한 재시도 금지. A07은 경합 테스트로 409와 일시 장애를 구분하고 재시도 필요성·대기 상한을 결정한다.
룸 잠금 없이 DB에 직접 쓰는 경로는 예약/제한 교차 무결성을 깨뜨릴 수 있어 금지한다.

## 관리 명령·세션 철회
권한 변경은 웹 UI가 아닌 접근 통제 명령으로, 공통 DB advisory transaction lock 하나로 권한 변경 명령끼리
직렬화한 뒤 대상 회원을 잠근다. 마지막 ADMIN인지 재확인하고 role/security_version/updated_at/감사를 함께 commit한다.
이 명령은 룸을 잠그지 않아 룸 쓰기와의 역순 잠금을 피한다. 사용자의 세션은 로그인 시의 버전을 보관하고
다음 인증 요청마다 DB 버전이 다르면 세션을 무효화·401 처리한다. 이미 처리 중인 요청을 소급 취소하는 것은 아니다.
첫 ADMIN 생성 명령도 같은 관리 잠금 아래 이미 ADMIN이 있으면 거절하며 임의 계정의 ADMIN 승격 기능으로 재사용하지 않는다.
A03 명령은 DB 자격 증명을 가진 허용 OS 작업자가 실행하며, 권한 변경에는 기존 ADMIN 이메일/비밀번호도 검증한다.
최초 생성은 별도 명시 명령으로만 허용하고 입력 actorId를 받지 않는다. 상세는 [인증 안내](a03-auth.md)를 따른다.

## 인덱스·Flyway·선행 관계
후보: reservations(member_id,start_at,id), (room_id,start_at,end_at) 부분 인덱스,
운영 검색(start_at,id)/(created_at,id), closures(room_id,start_at,end_at) 부분 인덱스, rooms(status,id).
배타 제약이 이미 만든 인덱스와 중복되지 않게 EXPLAIN ANALYZE·실제 데이터로 결정한다.
A02 공통 migration PR에서 btree_gist·members/rooms/reservations/closures·제약·audit_logs를 준비한다.
가용성 A05 이전 공통 테이블 준비, A07 잠금 계약 선행. 번호는 송원진이 예약·관리한다.
기존 적용 Flyway 수정/순서 뒤바꿈 금지, 새 migration으로 변경하고 ddl-auto=validate.
A02에서 확장 권한·깨끗한 DB 적용·업그레이드·JPA validate를 실제 검증한다. A01은 실행하지 않았다.

## V005 예약 연장 원본 종료 (2026-12-28)

`reservations.original_end_at TIMESTAMPTZ NULL`을 새 Flyway로 추가한다. NULL은 미연장이며 첫 연장의 UPDATE에서 이전 end_at을 원본으로 함께 기록한다. 이후 연장은 저장된 원본을 그대로 사용한다. 유효 원본 응답은 `COALESCE(original_end_at,end_at)`이다. CHECK는 원본이 있으면 `start_at < original_end_at <= end_at`을 요구한다. 숫자 정책은 서버 Rules에서 검증하며 DB에 별도60/240 기본값을 만들지 않는다.

V001~V004는 수정하지 않는다. 기존 행의 시간·ID·취소 이력·FK를 백필/변환하지 않고 기존 INSERT/취소 SQL과 호환한다. 원본을 클라이언트가 지정하거나 NULL로 되돌리는 API는 없다. 원본 보존은 공통 잠금/조건부 UPDATE 경로가 책임지며 권한 있는 직접 SQL 변경까지 불변으로 만드는 트리거는 이번 도입하지 않는다. 시간대와 JPA validate는 유지한다.

DDL의 ACCESS EXCLUSIVE 잠금과 CHECK 검증 비용은 존재한다. 운영 DB에 적용하지 않았으며 무중단/대규모 데이터 검증을 주장하지 않는다. 롤백 시 컬럼/원본 데이터를 삭제하지 않고 수정은 새 전진 migration으로 수행한다. 이미4시간으로 연장된 예약/신규 응답 필드의 이전 코드 호환성은 배포 전 별도 검토한다. 번호 V005를 송원진이 예약하며 다음 변경은 V006부터 조율한다.
