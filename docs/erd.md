# A01 데이터 모델·트랜잭션 초안
작성: 송원진 / 고유민 검토 대기. 실제 migration/제품 코드가 아니다.
정책 원문: [requirements.md](requirements.md), 응답 계약: [api.yaml](api.yaml).

```mermaid
erDiagram
    MEMBER ||--o{ RESERVATION : makes
    ROOM ||--o{ RESERVATION : receives
    ROOM ||--o{ CLOSURE : blocks
    MEMBER ||--o{ CLOSURE : creates
    MEMBER {
        bigint id PK
        varchar email UK
        varchar password_hash
        varchar name
        varchar role
        timestamptz created_at
    }
    ROOM {
        bigint id PK
        varchar name
        varchar description
        integer capacity
        boolean active
        timestamptz created_at
        timestamptz updated_at
    }
    RESERVATION {
        bigint id PK
        bigint member_id FK
        bigint room_id FK
        timestamptz starts_at
        timestamptz ends_at
        integer attendees
        varchar status
        timestamptz cancelled_at
        timestamptz created_at
    }
    CLOSURE {
        bigint id PK
        bigint room_id FK
        bigint created_by FK
        timestamptz starts_at
        timestamptz ends_at
        varchar reason
        boolean active
        timestamptz created_at
        timestamptz deactivated_at
    }
```

## 필드·삭제·조회 계약
- ID는 양의 정수 bigint이며 API에서는 JavaScript 정밀도 손실을 피하도록 숫자로만 구성된 문자열로 직렬화한다.
- MEMBER: email 최대 254자·앞뒤 공백 제거·소문자 정규화 후 UNIQUE, name 1~50자,
  password_hash는 평문 금지, role은 USER/ADMIN CHECK. 가입 API에 role 입력 없음.
- ROOM: name 1~100자, description 최대 1000자, capacity 1~100, active 기본 true.
  hard delete API 없음. 비활성 룸은 공개 목록/상세/가용성에서 숨기고 예약 내역에서는 보존한다.
- RESERVATION: starts_at < ends_at, attendees 1~100, status ACTIVE/CANCELLED,
  ACTIVE면 cancelled_at NULL, CANCELLED면 NOT NULL. 회원/룸 FK 삭제 RESTRICT.
- CLOSURE: starts_at < ends_at, reason 1~200자, active 기본 true,
  active면 deactivated_at NULL, 비활성이면 NOT NULL. 해제는 행 삭제 대신 상태 변경.
- 시각은 모두 timestamptz NOT NULL(위 nullable 항목 제외), 생성 시각은 서버가 기록.
- 예약 응답은 ROOM에서 조회한 현재 roomName을 포함한다. 룸 비활성에도 이름 제공, 과거 이름 스냅샷은 제외.
- 응답에는 password_hash/session_id/CSRF 내부 저장값을 노출하지 않는다. 세션 저장 전략은 A02에서 결정한다.
- 사용자 탈퇴와 개인정보 보존 기간은 MVP 제외. 공개 데모는 가상 계정·합성 데이터만 사용한다.

## 인덱스 후보
- MEMBER(email) UNIQUE.
- ROOM(active, id).
- RESERVATION(member_id, starts_at, id), (room_id, starts_at, ends_at) WHERE status='ACTIVE'.
- CLOSURE(room_id, starts_at, ends_at) WHERE active=true.
- 운영자 날짜 필터는 starts_at 인덱스 후보. 실제 데이터와 EXPLAIN으로 필요성을 검토하며 성능 향상을 미리 주장하지 않는다.
- 목록 정렬: 룸은 id ASC, 예약은 starts_at DESC/id DESC, 제한은 starts_at ASC/id ASC.

## 겹침과 쓰기 규약
두 구간의 겹침 조건은 existing.starts_at < requested.ends_at AND existing.ends_at > requested.starts_at.
모든 룸 관련 쓰기는 동일 트랜잭션에서 **룸 행 SELECT FOR UPDATE → 최신 상태 재조회 → 검증 → 변경 → commit**을 따른다.
PostgreSQL READ COMMITTED를 제안하며 잠금 획득 후 별도 조회문으로 최신 커밋 상태를 확인한다.
가용성 조회는 참고 정보이고 생성 트랜잭션에서 다시 확인한다.

| 작업 | 잠금 후 확인과 처리 |
|---|---|
| 예약 생성 | 룸 active·정원·시간 정책, ACTIVE 예약 및 활성 제한 겹침 검사 후 INSERT |
| 취소 | 예약의 room_id로 룸 먼저 잠금, 예약 재조회·소유권·상태·시각 검증 후 CANCELLED |
| 제한 등록 | 룸 잠금·존재 검사, 유효 시간과 ACTIVE 예약/활성 제한 겹침 검사 후 INSERT |
| 제한 해제 | 룸 잠금, 제한 재조회 후 active=false. 반복 해제는 같은 최종 상태로 200 |
| 룸 변경 | 룸 잠금, 정원 축소 시 ends_at > 서버 현재 시각인 ACTIVE 예약 참석 인원 확인, 기존 예약 보존 |

락 순서는 ROOM → RESERVATION/CLOSURE로 통일한다. 인증·기본 입력 검증은 사전 수행해도 되지만
상태·시간·권한의 최종 판정은 트랜잭션 안에서 수행한다. 요청 간 room_id/member_id 변경은 허용하지 않는다.

겹침은 409(RESERVATION_CONFLICT/CLOSURE_CONFLICT), 예약 후 시작된 취소는 409(CANCELLATION_CLOSED).
잠금 대기 시간은 A02/A07에서 설정·검증한다. 잠금 타임아웃은 겹침 성공으로 해석하지 않고
503(SERVICE_BUSY)로 응답·기록하는 것을 제안한다. 내부 오류·SQL은 숨긴다.

대안: PostgreSQL 배타 제약은 예약 간 겹침을 DB에서 강제할 수 있으나, 예약과 제한 간 정합성은 별도 규약이 필요하다.
MVP는 룸 행 잠금으로 공통 쓰기를 직렬화하고 실제 PostgreSQL 경합 테스트로 검증한다. SQL 직접 쓰기가 이 규약을
우회할 수 있다는 한계와 많은 요청이 같은 룸에 몰릴 때의 대기 비용을 기록한다.

## migration 계획
A01 계약 → A02 최소 MEMBER/ROOM/RESERVATION/CLOSURE 스키마 순차 PR → 기능별 확장.
가용성 A05가 예약 테이블 A07·제한 테이블 A10의 최초 생성에 막히지 않게 순서를 조정한다.
번호 예약 장부를 이슈에 남기고 이미 적용된 migration은 수정하지 않는다. 세션 DB 저장 채택 시 별도 계약을 추가한다.
