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
| 초기 로컬 실제 PG/HTTP | 착수 당시 Docker socket 연결 불가 | 당시 NOT RUN |
| 후속 로컬 실제 PG/HTTP | source951156a / verify_api_contract.py, Linux ARM64 | PASS10operation·응답50건·최종DB·자기정리 |
| 최초 실제 API/서버 회귀·CI | 제품67bfabb / backend49726939312 | PASS10operation·응답50건·최종DB/정리·기존CI5 SUCCESS |

Python3.13/PyYAML6.0.3/jsonschema4.26.0은 기존 고정 도구를 재사용한다.
기준 앱 소스/Java 의존성/Flyway/프론트는 PR25와 같고 새 응답 검증기 제품05371a3을 추가했다.
검증 오류의 비밀 canary 미출력, 외부 참조 거절, operation/status/media/code/204/ID/시각/coverage·JSON wire 경계와 신호 정리를22개로 검사한다.
DB 없이 단위 검사가 통과한 사실을 실제 API 응답 성공으로 기록하지 않는다.

## 남은 조건

현재10개 API의 실제 PostgreSQL/HTTP 검증은 로컬 및 원격에서 수행했고, 미구현 기능의 후속 통합 검증이 남아 있다.
A06/A08/A10 미구현10개 operation, 전체 A11 동시성·수용 시나리오와 배포는 별도다.
독립 최종 검토와 보완은 아래에 기록하며, 최종 커밋의 CI 상태는 PR27 Checks/이슈26으로 확인한다.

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

## 최신 dev 동기화와 로컬 실제 실행

PR10이 squash 병합된 최신dev8b150161baba71f557f98ef6266716d62c2a6508를 반영했다.
해당tree는이미반영한원본886cdcd와동일함을확인했고, 표준merge14개충돌에서각incoming파일이원본과같은지대조했다.
최신예약/운영자/검증기내용을보존한결과merge전b8ba33a와merge후951156a의전체파일tree가동일했다.
새내용을버린것이아니며중복squash의ancestry만반영했다. 동기화후PR27은MERGEABLE을확인했다.
충돌상태였던b8ba33a에는CI가생성되지않았고이를성공으로세지않는다.

이후Docker연결이다시가능해져원인/호스트설정은변경하지않고source951156a에서새검사만실행했다.
명령: DOCKER_HOST를개인전용socket으로설정한 python3 backend/scripts/verify_api_contract.py.
완료시각UTC 2026-12-16T16:05:02.966761+00:00, LinuxARM64/Java21·실제PostgreSQL17.12.
결과: 실제10operation/응답50건·가용26→24·최종DB ACTIVE1/회원소유1·자기서버/컨테이너/익명볼륨정리 PASS, exit0.
검사컨테이너는studyroom-api-contract-e77b0acb67af였고기존개발/미리보기자원에는접근하지않았다.
초기로컬불가와후속성공을구분하며운영환경복구/배포검증성공으로확대해석하지않는다.
