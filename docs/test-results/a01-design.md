# A01 설계 문서 검증 기록

- 검증자: 송원진 작업의 AI 개발 보조 실행. 고유민 리뷰 아님.
- 실행 일시: 2026-12-03T03:42:09.011766+00:00
- 기준: dev faf217a22557f8daa27b7195d02d304a30878c28에서 분기한 A01 문서 작업 트리.
- 환경: Python 3.13.15, PyYAML 6.0.3, openapi-spec-validator 0.9.0.
- 이 기록은 문서 계약 검증이며 제품 기능·보안·성능 검증을 뜻하지 않는다.

| 요구사항 | 확인 방법 | 결과 |
|---|---|---|
| REQ-001 | 이용자/운영자 흐름·A02~A13 수용 조건 문서 검토 | PASS (초안 있음) |
| REQ-002 | `python -m openapi_spec_validator docs/api.yaml` | PASS: docs/api.yaml: OK |
| REQ-002 | Python 인라인 검사: operationId 중복·경로 변수·ADMIN 보안·변경 요청 CSRF·로컬 참조 | PASS: 18 operations, 9 writes, 109 references |
| REQ-002 | 추가 설계 검토 후 정원 축소 기준·비활성 룸 이름 보완 | PASS (문서 정합성 검토, 실제 기능은 미검증) |
| REQ-003 | 모든 정책을 제안으로 표시, a01-review에 고유민 체크박스 미체크 유지 | PASS |
| REQ-004 | 상대의 정책 합의·PR 승인 | MANUAL / 대기 |

## 아직 실행할 수 없는 검증
- Spring/React 빌드·자동화 테스트: NOT RUN — 제품 코드·실행 설정 없음.
- PostgreSQL migration/동시성: NOT RUN — DB·제품 코드 없음.
- 브라우저 E2E·수동 기능 검증·배포: NOT RUN — 실행 가능한 앱 없음.
- 브랜치 보호·CI 실제 차단: NOT RUN — A02 이후 관리자와 확인 필요.

## 검토 후 변경
- 종료 시각이 현재 이후인 ACTIVE 예약 전체를 정원 축소 검사 대상으로 통일.
- 예약 응답에 roomName 추가. 현재 이름 제공, 과거 이름 스냅샷은 제외.
- main → dev 동기화 PR을 출발 브랜치 검사 예외로 명시.
- A05 이전 공통 스키마, A02 최소 CI 선행을 정책 제안으로 기록.

## 남은 위험
실제 DB 잠금·세션/CSRF·권한·시간 경계는 아직 구현하지 않았다. 고유민의 정책 검토·합의가 필요하다.
GitHub 이슈 생성은 연동 API 403으로 실패했으며 실제 이슈 번호가 없다. PR 게시 상태는 최종 안내에서 확인한다.
