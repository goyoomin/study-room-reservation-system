# A08 취소 시각 판단 준비

고유민 담당 A08의 독립 시간 판단 책임을 설명한다. 본인 조회·취소 API의 현재 범위는 [API 안내](a08-my-reservations-api.md)를 확인한다.

`CancellationPolicy`는 **인증과 소유권 확인, 룸 잠금, 예약 재조회가 끝난 이후**의 상태와 서버 시각을 입력받는다. CANCELLED 반복 요청은 시작 시각과 관계없이 `ALREADY_CANCELLED`이며 HTTP 연결 단계에서 본문 없는 204로 처리한다. ACTIVE 예약은 시작 시각이 서버 현재보다 엄격히 미래일 때만 `CANCEL`, 그 외는 `ALREADY_STARTED`로 처리하며 HTTP 연결 단계에서 409 `RESERVATION_ALREADY_STARTED`로 매핑한다.

`now`는 룸 잠금 획득 후 서버의 Clock에서 취득해야 한다. 클라이언트 입력, 잠금 전 시각 또는 가용성 응답을 재사용하지 않는다. 이 코어는 소유권·인증·락·DB 상태 변경·동시성·응답·캐시를 수행하거나 보장하지 않는다. 본인의 취소 대상이 아니면 먼저 동일 404로 처리해야 한다.

예약 Entity/DTO와 실제 생성 경로는 PR #21과 그 선행 작업의 검토·통합 이후 대조한다. 최초 A08 요구사항·잠금·동시성 수용 조건은 [requirements](requirements.md), [erd](erd.md), [test plan](test-plan.md), [collaboration](collaboration.md)을 따른다.
