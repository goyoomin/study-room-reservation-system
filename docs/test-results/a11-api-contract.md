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
| 신규 응답 검증기 | python3 -m unittest discover -s backend/scripts/tests -v | PASS23, 모듈부재·신호정리·JSON wire·redirect RED→GREEN |
| 로컬 JAR 빌드 | bootJar --max-workers=2 --no-daemon --console plain | PASS4작업 실행·4s·exit0 |
| 로컬 실제 PG/HTTP | Docker socket 연결 불가 | NOT RUN |
| 최초 실제 API/서버 회귀·CI | 제품67bfabb / backend49726939312 | PASS10operation·응답50건·최종DB/정리·기존CI5 SUCCESS |

Python3.13/PyYAML6.0.3/jsonschema4.26.0은 기존 고정 도구를 재사용한다.
기준 앱 소스/Java 의존성/Flyway/프론트는 PR25와 같고 새 응답 검증기 제품05371a3을 추가했다.
검증 오류의 비밀 canary 미출력, 외부 참조 거절, operation/status/media/code/204/ID/시각/coverage·JSON wire 경계와 신호 정리를22개로 검사한다.
DB 없이 단위 검사가 통과한 사실을 실제 API 응답 성공으로 기록하지 않는다.

## 남은 조건

현재10개 API의 성공·오류·DB최종상태와 전용 자원 정리를 실제 PostgreSQL/HTTP에서 실행해야 한다.
A06/A08/A10 미구현10개 operation, 전체 A11 동시성·수용 시나리오와 배포는 별도다.
초안 PR의 실제 CI 결과와 최종 코드 검토를 확인한 뒤 완료 상태를 갱신한다.

## 최초 실제 실행과 추가 보완

제품67bfabb의 원격backend-test49726939312에서2026-12-16 05:35UTC에 실제10operation/HTTP응답50건이 원래 명세를 통과했다.
가용성26→예약201→동일예약409/잘못된시간400→가용24, 최종DB ACTIVE1/회원소유1을 확인했다.
401403404400409429503·빈페이지total·최소개인정보·자기임시자원정리도 실제 실행했다.
미구현10개는 NOT_IMPLEMENTED로 출력했고 코드/명세 완화 없이 최초 응답이 일치했다.
같은head의원격필수CI5가모두성공했다. 신규보완이후최종head의결과는PR27 Checks/이슈26에별도로기록한다.

검사기에SIGTERM을보냈을때finally정리를건너뛰는RED를실제자식프로세스와Docker대역의자원marker로재현했다.
SIGTERM을SystemExit143으로처리하고정리·기존handler복원을거치도록보완해같은검사가GREEN이됐다.
대역은Docker명령경계만대체하며실제PG정리성공과혼동하지않는다. JVM종료경합의ProcessLookupError와JVM정리실패도컨테이너정리를막지않게처리했다.

PythonJSON디코더가NaN/Infinity/-Infinity·UTF-16본문을수용하는RED도재현했다.
UTF-8명시디코딩과비표준상수거절후22개전체검사GREEN을확인한다.
서비스의정상응답은처음부터명세에맞았으며이보완은검사기의실패/종료경계를강화한다.

## 독립 최종 검토 보완

source6240ed2에서도CI5가모두성공했고응답50건·기본단위22·최종DB·정리의실제실행을확인했다.
독립검토1회에서Critical0/Important1/Minor0: 기본urllib가302를따라가뒤의200을원래API성공으로기록하는문제를발견했다.
실제루프백서버의302→200페이지로ContractViolation이발생하지않는RED를재현했다.
redirect거절handler를추가한뒤같은검사에서302실패·대상미접속·coverage미추가·응답통과건수0을확인하고전체23개를검증한다.
앱/명세를바꾼것이아니며검사기가계약위반을숨기지못하도록보완했다. 추가독립재리뷰는요청하지않는다.
최종수정source의실제API/전체CI결과는PR27 Checks와이슈26에확인시각·SHA로남긴다.
