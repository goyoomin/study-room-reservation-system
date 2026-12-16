# A11-1 API 응답 계약 회귀 검증 기록

송원진, 2026-12-16 UTC. 개인 branch wonjin/feature-a11-api-contract.
기준 dev243af0b, 원본 PR25/head51ee0fe 통합 foundation9ef9bba.
[설명](../api-contract-regression.md), [공동 영향](../collaboration.md)을 따른다.
전체 A11 완료/상대 승인/선행 병합 완료를 뜻하지 않는다.

## 현재 결과

| 범위 | 명령/근거 | 상태 |
| --- | --- | --- |
| 기준 문서/API 계약 | python3 scripts/validate_docs.py | PASS20operation/23schema/16요청계약 |
| 기준 PR 경로 규칙 | python3 -m unittest discover -s scripts/tests -v | PASS7 |
| 신규 응답 검증기 | python3 -m unittest discover -s backend/scripts/tests -v | PASS19, module부재RED→GREEN |
| 로컬 JAR 빌드 | bootJar --max-workers=2 --no-daemon --console plain | PASS4작업 실행·4s·exit0 |
| 로컬 실제 PG/HTTP | Docker socket 연결 불가 | NOT RUN |
| 실제 API/서버 회귀·CI | 새 초안 PR에서 실행 예정 | NOT RUN |

Python3.13/PyYAML6.0.3/jsonschema4.26.0은 기존 고정 도구를 재사용한다.
기준 앱 소스/Java 의존성/Flyway/프론트는 PR25와 같고 새 응답 검증기 제품05371a3을 추가했다.
검증 오류의 비밀 canary 미출력, 외부 참조 거절, operation/status/media/code/204/ID/시각/coverage 경계를19개로 검사했다.
DB 없이 단위 검사가 통과한 사실을 실제 API 응답 성공으로 기록하지 않는다.

## 남은 조건

현재10개 API의 성공·오류·DB최종상태와 전용 자원 정리를 실제 PostgreSQL/HTTP에서 실행해야 한다.
A06/A08/A10 미구현10개 operation, 전체 A11 동시성·수용 시나리오와 배포는 별도다.
초안 PR의 실제 CI 결과와 최종 코드 검토를 확인한 뒤 완료 상태를 갱신한다.
