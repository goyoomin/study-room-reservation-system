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


## 2026-12-26 최신 통합과20개 전체 operation 계약

기준 PR27 `f908eec4194f73035ad75860736503bd58380235`, incoming PR23 `6777f633afa858176de8a1580be57ae0f5564f5c`(dev `bdbc49e` 포함). 원본 merge로 최신 기능을 보존한다. 충돌9곳 중 프론트6곳은 최신 PR23 원본을 사용했고 공동 문서3곳은 A11/A12 이력과 최신 통합 이력을 함께 유지했다. API/ERD·서버 제품/Java 테스트·프론트 전체·Java/npm 의존성·브라우저 실행기는 incoming과 동일하다. 기존 PR27 Docker/Compose·응답 검사 CI 기여를 유지한다.

실패 회귀는 이전10개 범위 누락1FAIL, 정상 응답 coverage 미구현2ERROR를 먼저 확인했다. 이후20개 전체 구현 선언과 정상2xx coverage를 추가하여 새3개/전체 Python26개 PASS를 확인했다. 정상401/403/404를 확인한 것만으로 정상 응답 검증을 마쳤다고 세지 않으며, 잘못된204 본문도 성공으로 집계하지 않는다. lifecycle의 임시 복사 fixture에는 신규 helper를 함께 포함했고 실제 SIGTERM 자식프로세스 검사를 유지한다.

실제 HTTP 시나리오는 룸 관리/본인 예약/제한10개를 확장한다. USER·ADMIN·익명 권한, 타인404/CSRF403, 중복·정원/예약/제한 충돌409, description:null, 비활성 중 예약 보존/본인취소, 반복 취소·해제204/상태 시각 불변,1분 및30일 초과 운영 제한, 가용성26→24→23→24→26→24와 최종 ACTIVE1/CANCELLED1·RELEASED2·제한 감사4를 검사한다. 브라우저나 경합 검증을 대체하지 않는 순차 API 계약/상태 검사다.

이번 로컬 PostgreSQL/서버 전체 suite/실제 서버 Playwright/Docker 이미지 검사는 최근 native-thread·Docker 장애 이력으로 NOT RUN이다. 로컬 단위/문서·정적 검사와 실행 JAR 빌드는 실제 결과에 따라 구분하고 JAR 빌드를 서버 테스트 실행으로 세지 않는다. 과거10개/응답50건·단위23개·과거 CI는 당시 이력이며 이번20개 검증의 성공으로 소급하지 않는다. 최종 같은 HEAD CI5에서 주요 단계/원시 로그·최신 check ID로 실제20개 operation/정상 응답 coverage·전체 backend/JAR/Compose/컨테이너·Playwright27/모의22·Vitest145의 실행 결과를 확인하고 PR27 Checks와 이슈26에 기록한다.

독립 검토 및 최종 원격 실행의 성공 여부는 실제 확인 후 이슈26에 별도로 남긴다. PR34 동일 ADMIN 재확인 때 운영 제한 입력/필터 소실 P2는 이번 검사의 미해결 차단 조건이며 수정·전파·회귀 및 상대 사람 승인이 실제 dev 병합/서비스 수용에 필요하다. 기존 실행 소스/JAR·계정/타 PR·사용자 파일을 보존하며 전체A11/운영수용·학교SSO/실기기/HTTPS·배포 완료를 뜻하지 않는다.

독립 검토에서 재예약201 이후 가용성24를 출력하지만 마지막 재조회를 하지 않은 검증 누락을 지적받았다. 재예약 직후 공개 가용성 API를 다시 호출하고24슬롯을 단언하도록 보완했다. 기존 단계의 성공을 마지막 단계 성공으로 확대하지 않으며 실제 최종 경계의 실행 결과는 최종 CI에서 확인한다.
