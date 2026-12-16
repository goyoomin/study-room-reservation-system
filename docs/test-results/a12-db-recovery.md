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
