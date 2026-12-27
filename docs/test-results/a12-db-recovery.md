# A12-2 백업·복원 검증 기록

송원진, 2026-12-16 UTC. branch wonjin/feature-a12-db-recovery.
기준 dev8b15016 + PR27/headf908 원본 통합3435be7.
[실행 설명](../db-recovery.md)과 [공동 영향](../collaboration.md)을 따른다.
상대 승인·선행 PR 실제 통합·전체 A11/A12·운영 배포 완료와 구분한다.

## 단위 검사와 초기 실행

- 신규 recovery_archive 모듈 부재 RED → binary custom 헤더/0600/기존 파일·symlink 보존/부분 파일 제거/안전한 오류/SIGTERM 실제 프로세스 검사 GREEN.
- python3 -m unittest discover -s backend/scripts/tests -v: 기존23+신규6=29 PASS(제품57a93e7).
- bootJar --max-workers=2 --no-daemon --console plain: Java21/Linux ARM64,4작업 실행,4초,exit0.
- 첫 실제 PG 복원 검사: 백업/원본 중지·손상 백업 거절·후반 제약 충돌 롤백 후 snapshot 차이로 FAIL.
  실패 실행에서도 자기 JVM·DB2개/볼륨·백업을 정리했다.
- 진단 재현에서 행/시퀀스/다른 구조는 같고 네 CHECK의 배열 cast 표현만 다른 것을 확인했다.
  PG17의 varchar[]→text[] 재파싱 표현을 좁게 통일하고 상태 값·검증 경계는 보존했다.
  신규 동등/비동등 단위 검사 RED→GREEN 및 실제 복원 상태 CHECK 거절 검사를 추가했다.

## 로컬 실제 검증과 최종 확인

최종 SHA 원격 CI 결과는 PR29 Checks와 이슈28의 실행 SHA·로그로 확인한다. 확인되지 않은 결과를 성공으로 세지 않는다.
API/DB 스키마/Flyway/앱/프론트·의존성 버전은 변경하지 않는다.

2026-12-16T16:51:49.302475+00:00 로컬 Linux ARM64/Java21/PostgreSQL17.12 실제 리허설 exit0.
명령: python3 backend/scripts/verify_db_recovery.py.
결과: 백업/source중지·손상archive거절·후반충돌전체롤백·6테이블/5identity/모든행/무결성/Flyway대조·복원JAR로그인/관리자/가용성22·예약409/201·23503/23514/23P01·최종ACTIVE2/CANCELLED1·자기JVM/DB2/volume/archive정리 PASS.
전체 Python31개(3.193s), 문서20operation/23schema/16계약/96링크와 PR규칙7개 PASS.
제품57a93e7/9905a44507c029d4485c057d8299996ecfa9cb6e. 최종 기록 커밋의 SHA·원격 결과는 PR29와 이슈28에 별도로 남긴다.

## 독립 최종 검토

base3435be7..9905a44의 신규9파일을 독립 검토1회: Critical0/Important0/Minor0, 수정이 필요한 확정 결함 없음.
검토자는 직접 Python31개(3.223s), 문서96링크, PR규칙7개를 재실행했고 Docker 리허설은 동시 실행하지 않았다.
검토 후 앱/정책/검증기 소스 수정은 없으며 최종 기록만 갱신한다. 추가 재리뷰는 요청하지 않았다.
운영 DB/기존 DB 교체·전역 권한·PITR/보존·다른PG버전·강제종료/전원손실·적대적 로컬 경로 변경·기존앱 전체 재리뷰·미구현 API·호스트 복구·전체 수용/인적 승인은 이번 기술 검토 범위 밖이다.
자동/독립 기술 검토는 고유민의 실제 승인이나 PR 병합 허가를 대체하지 않는다.

## 2026-12-27 최신 통합 검증

송원진 / 기준 `85c39b85250563b5d45bca7874d21f98d1b0bcc7` + incoming PR25 `275e4b267749e8eff99611b3af2ba06dff13754f`(devbdbc 포함). 원본 merge를 준비한 변경 작업트리에서 아래 로컬 검사를 실행했다. 최종 제출SHA/원격 결과는 PR29 Git/Checks·이슈28에 기록한다. 이전2026-12-16의 실제 복원 성공을 새SHA 성공으로 소급하지 않는다.

- 기준 Python31·문서20operation/23schema/16요청계약·PR경로7 PASS.
- 통합 후 `python3 -m unittest discover -s backend/scripts/tests -v`: 최신47+기존복원8=55 PASS/4.333초. `python3 -m unittest discover -s scripts/tests -v`:13 PASS/15.450초.
- `python3 scripts/validate_docs.py`:20operation/23schema/16계약 PASS. `python3 -m compileall -q backend/scripts scripts`, `git diff --check` PASS. 실행 시작은 2026-12-27T15:06:38.909137+00:00이며 환경은 Linux aarch64/Python3.13.15이다.
- 충돌collaboration/test-plan의 양쪽 추가 이력·고유 복원 기록은 누락 없이 보존했다. 예전 공통 구정책/10개API 여섯 행은 이미D15/API20으로 대체된 것이므로 과거 값으로 되돌리지 않았다. 최초 보조Counter가 이 정상대체까지 불변으로 보아 중단된 것은 보조 검증 범위 오류였고, 구분 후 재검증했다.
- incoming272파일의 canonical Git blob이 원본과 일치한다. worktree 바이트는 .gitattributes의 gradlew.bat CRLF 변환1개 외 동일하며 정규화 후 해당 원본도 같다. 최초 raw 비교 중단은 이 속성 변환 관측이며 Wrapper 변경이 아니다. 백업4파일은85 원본과 바이트가 같다.
- workflow는 incoming전체+기존 마지막 복원 단계와 구조가 정확히 같고, Python55의 discovery는1회다. 앱/FE·API/ERD·스키마/Flyway·의존성/lock·실제브라우저 실행기는 최신 원본을 유지한다.

이번 로컬 실제PG/전체Java/JAR/브라우저/이미지는 최근 native-thread·Docker 장애와 미리보기 보존 때문에 NOT RUN이다. 같은 제출SHA CI5에서 실제 복원 단계와 주요 기존 단계/원시 로그를 확인한다. 확인 전 원격 성공을 선기록하지 않는다. API20·브라우저는 별도 검사 DB이며 복원 target 전체 API/화면 수용으로 세지 않는다. PR34 P2·사람승인·실제dev병합·운영복원/배포·전체 A11/A12 수용은 별도로 남는다.
