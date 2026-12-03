# A01 Task Brief
Type: other (설계 문서)

## Goal
송원진이 요구사항·예약 정책·API·DB 초안을 작성하고 고유민이 검토할 PR을 준비한다.

## Inputs / Outputs
- 입력: studyroom-team-plan.pdf A01, 사용자 지시, 기존 README.
- 출력: docs/requirements.md, docs/api.yaml, docs/erd.md, docs/collaboration.md, docs/a01-review.md.

## Constraints
- Java/Spring Boot, React/TypeScript, PostgreSQL. A02 코드·실행 골격은 범위 밖.
- 개인 브랜치 → dev PR → main PR. 직접 dev/main 푸시·승인 대행 금지.
- 실제 수행자 송원진. 고유민의 검토와 합의는 아직 이루어지지 않았다.

## Evaluation
- OpenAPI 문법·참조·예제와 정책/ERD 일치 검증, git diff 점검, 상대의 설계 승인.

## Requirements
- REQ-001 (must): 이용자·운영자 흐름과 기능별 수용 조건 명시.
- REQ-002 (must): API/DB/시간·권한·경합 규약을 일관되게 정의.
- REQ-003 (must): 미확정 제안과 실제 합의 상태 구분.
- REQ-004 (must): dev 대상 PR과 상대 검토를 거쳐 완료 처리.

## Facts vs assumptions
- FACT: 송원진/고유민 2인, 주 담당과 상호 리뷰, A01 시작 요청.
- ASSUMPTION: 독점 룸 예약·30분 단위 등 정책은 검토용 제안.

## Repository
- Baseline: README 1개뿐, 제품 코드·의존성·테스트 명령 없음. 테스트 NOT RUN (미구축).
- Change: 위 문서, TASK_BRIEF.md, README.md의 안내와 오타 수정, 검증 기록.
- Leave: main/dev, 제품 코드, 팀원 계정·승인, 보호 설정.

## Plan
1. 기존 상태 확인 → 2. 설계 초안 → 3. 문서 검증 → 4. 개인 브랜치 커밋·PR.

## Decision log
- A01에서 예약/제한 테이블 계약 선행 정의 → A05 가용성 개발 의존성 해소.
- 공통 모델·최소 CI는 A02부터 마련하고 A12에서 확장하도록 제안.
