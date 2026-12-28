# A01 공동 설계 문서 검증 기록

## PR 리뷰 반영 검증 — 2026-12-03
- 검증시각 UTC: 2026-12-03T13:45:48.548891+00:00
- 기반 SHA: 9802faea1ffce0c08f91a20c95495f07c876b113, 이후 리뷰 반영 작업 트리.
- 명령: `python scripts/validate_docs.py` → API20/스키마23/CSRF10/참조167/계약16/문서링크35/오류코드20 PASS.
- 명령: `python -m unittest discover -s scripts/tests -v` → 7개 PASS(정상/오류·포크위장·동기화예외·누락메타데이터).
- 테스트 우선: 이름 변경 전 계약 검사 실패를 확인한 뒤 수정 후 통과. PR경로 미구현 상태에서 정상경로4건 실패,
  규칙 구현 후 전체7개 통과. 제품 기능 테스트를 실행한 것은 아니다.
- A01 CI는 a01-docs/source-policy만 추가. 최초 GitHub 실행 상태는 푸시 후 PR/실행링크로 보고한다.
- dev 보호는 실제 조회 protected=true, required checks=[]였다. 필수검사등록/차단확인은 관리자 후속조치.
- 제품CI/PG/브라우저 테스트는 여전히 NOT RUN. 공동 승인도 대기 상태.

## 이전 A01 검증 기록 (리뷰 반영 전 이력)
아래 기록은 이전 커밋 작성 당시의 상태다. 현재 리뷰 반영 결과는 위 절과 새 CI/댓글 증거를 기준으로 한다.

## 대상·환경
- 실행자: 송원진 작업의 AI 개발 보조. 별도 설계 검토도 AI 보조이며 고유민의 사람 리뷰가 아니다.
- 실행시각(UTC): 2026-12-03T04:02:47.760237+00:00
- 기반 커밋 SHA: `0e51ee170502f3dd4c19949cfec3fdac0d5e2dfd`. 검사 대상은 이 기반 위의 사용자 결정사항 반영 작업 트리.
- 최종 커밋 후 같은 검사를 다시 실행하고 그 SHA·결과를 PR 본문에 기록한다. 보고서 자체에 자기 커밋 SHA를 미리 꾸며 넣지 않는다.
- Python 3.13.15, PyYAML 6.0.3, openapi-spec-validator 0.9.0.
- Node24.22.2/npm11.19.1/gh2.106.0 확인. Java/Gradle/psql/Docker 미설치, 앱 의존성·제품 코드 없음.
- 명세 검사는 제품의 런타임·보안·DB 무결성을 실행 검증한 결과가 아니다.

## 실제 수행한 검사
| 요구사항 | 검사·증거 | 결과 |
|---|---|---|
| REQ-001 | 사용자29절을 requirements/decisions의 대응표 및 테스트 계획과 대조 | PASS (반영 여부, 공동 승인 아님) |
| REQ-002 | `python -m openapi_spec_validator docs/api.yaml` | PASS: docs/api.yaml: OK |
| REQ-002 | Python 정적 검사로 정확한 경로/메서드·operationId·참조·204/CSRF·오류 대응 확인 | PASS: 20 API, 23 schemas, 10 writes, 167 references, 20 오류코드 |
| REQ-002 | JSON Schema 정상/잘못된 요청·큰문자열ID·null/unknown/길이 검사 | PASS: 15건 |
| REQ-002 | [requirements와ERD](../erd.md)·API 상태/필드·정책·배타제약3개·잠금/commit오류 교차 확인 | PASS (실제 SQL 실행 아님) |
| REQ-003 | 공동 승인 대기 문구·고유민 체크 미완료·A02 시작 금지 점검 | PASS |
| REQ-004 | 개인브랜치 작업, dev/main 변경 여부·원격게시 상태는 최종 PR 참조 | 공동 승인/보호규칙 확인은 MANUAL/대기 |
| REQ-005 | 공식 Boot문서/BOM·springdoc/Node/Vite·npm peer 실제 조회, 도구/스킬 파일 존재 확인 | PASS (메타데이터 조회, 실제 통합빌드 NOT RUN) |
| REQ-006 | PDF 담당/시간 합계 원진100·유민100, schema/잠금선행·협업·지침 제외 점검 | PASS (예상시간, 실제기여 아님) |

### 정적 계약 검사 범위
- 원문이 정한20개 경로/메서드와 정확히 일치, 모든경로 /api/v1, operationId 고유.
- path변수의 required 파라미터, ADMIN 인증/권한표시, 모든변경요청 X-CSRF-TOKEN.
- DELETE/로그아웃204에 본문 없음. 오류코드별 HTTP 응답·application/problem+json, 429/503 Retry-After 정의.
- OpenAPI3.1에는 nullable 구문 대신 JSON Schema null union, 모든 로컬 참조 해석 가능.
- 정책180분/14개날짜/제한43200분, 상태3종·startAt/endAt/attendeeCount·문자열ID 확인.
- JSON Schema15건: 큰BIGINT문자열허용·숫자ID거절, 인원0/101거절·unknown memberId거절·오프셋누락거절,
  빈PATCH거절·description:null허용·status혼입/공백이름거절, 짧은이름/암호거절·이메일trim입력허용·ID0거절.
- 길이·필드 제약 검사만으로 암호확인일치/UTF8바이트/동적 시간/정원·동시성은 보장되지 않는다.
- 링크는 최종 보고서 작성 후 재검사하며 최종 개수는 실행 결과/PR에 기록한다.

## 별도 설계 검토
초기 검토의 정원축소 기준/비활성룸명 누락은 이전 초안에서 보완했다.
이번 결정안 반영 후 요구사항/API/DB/구조/결정/테스트/협업의 구현 차단 모순이 없다는 AI 검토를 받았다.
이 결과가 공동 승인·제품 동작 검증을 대신하지 않는다.

## 미실행·남은 위험
- 제품 단위/API/통합/E2E·브라우저/성능: NOT RUN — 제품/도구 미구축.
- PG17/Flyway/btree_gist/배타제약·룸잠금·세션철회·권한명령·rate-limit: NOT RUN — A02이후 실제 검증 필요.
- 세부 버전 고정·전체 peer/Gradle 해석·실행조합: NOT RUN. architecture의 조회값은 후보/지원범위 증거.
- dev 보호 조회 API는404: 미설정인지 현재 권한으로 보이지 않는지 단정할 수 없어 미확인. 관리자와 실제 차단 확인 필요.
- 고유민의 최종 문서/정책 승인: MANUAL/대기. 추가 보안/감사 범위는 실제시간 재산정 필요.
- A02 제품코드·CI workflow·DB변경·배포·main/dev 직접반영은 수행하지 않음.

## 이전 검증 이력 보존
커밋0e51ee1의 구 초안은 OpenAPI3.0·18개API·9개CSRF변경요청·109참조·14문서링크 검사 통과 기록이었다.
그 당시 최대4시간/30일 정책은 사용자 결정으로 대체됐다. 이전 PASS를 현재 새 계약의 검증 증거로 재사용하지 않는다.

## 2026-12-27 D15 명세 확장값 정합화

담당 송원진. 기준 `e4954dd2c1ac4b5ad5569616a58863c733d33ffb`의 변경 작업트리에서 검사했다. 제출 커밋과 원격 결과는 PR25의 Git/Checks 및 이슈24에 연결한다. 환경은 Linux aarch64·Python 3.13.15이며 최초 GREEN 시작은 2026-12-27T14:32:39.919694+00:00이다.

`maxClosureMinutes: 43200`과 검사기의 같은 고정값이 D15의 최대 기간 미설정과 달랐다. 기존 키를 보존해 명시적 null로 정정하고, 0/누락/문자열과 구분하는 뜻을 D15에 기록했다. API 경로·요청/응답 schema·실행 제품 및 일반 예약 정책은 바꾸지 않았다.

- 새 회귀6개를 기존 명세/검사기에 먼저 실행: 3FAIL/0ERROR. 현 문서의43200, 명시적null 거절, 과거43200 허용이 각각 실패 원인이다.
- 보완 후 `python3 scripts/validate_docs.py`: OpenAPI3.1,20개 operation·23개 schema·16개 요청 계약 PASS.
- `python3 -m unittest discover -s scripts/tests -v`: 새 정책6개+기존 PR 경로7개, 총13 PASS. 실제 검사기를 별도 파일/CWD에서 호출하며 원본 명세를 수정하지 않는다. null 허용,43200·0/음수/불리언/문자열/배열·누락 거절, 예약 단위/최소/최대/날짜 범위 오변경 거절을 확인했다.
- `python3 -m unittest discover -s backend/scripts/tests -v`: 기존47 PASS.
- `git diff --check`: PASS. docs CI의 기존 unittest discover 명령은 유지하고 단계명만 범위에 맞게 바꿨다.

로컬 PostgreSQL·전체 Java 서버·실제/모의 브라우저·Docker 이미지는 이번에 실행하지 않았다(NOT RUN). 문서/검사 변경이며 최근 native-thread/Docker 장애와 기존 미리보기 보존을 고려했다. 최신 제출 SHA의 원격 CI5개와 실제 실행 단계는 별도로 확인한다. 이 기록은 원격 CI의 미확인 결과를 성공으로 선기록하지 않는다.

PR34의 같은 ADMIN 재확인 후 초안/필터 소실 P2는 그대로 남는다. 이번 문서 정합화는 사람 승인·Ready 전환·병합·배포·전체 운영 수용을 뜻하지 않는다.
