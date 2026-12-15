# A09 운영자 예약 현황 검증 기록

작성·실행 송원진, 2026-12-15 UTC. 기준 dev243af0b, branch wonjin/feature-a09-admin-reservations.
선행 PR21 head49eb065의 원본 작성자/커밋을 보존해 개인 merge한 통합 기준a8aab80이다. 선행 승인/병합 완료 주장은 하지 않는다.
API 제품431f6de, 첫 화면 제품b50c74f. 후속 보완·최종 제품 SHA와 원격CI 상태는 제출 시 기록한다.

## 실행 환경과 명령

Linux ARM64/Jupyter, Java21.0.13.1+2·Boot4.1.3·Gradle9.9.3, Node24.22.2/npm11.19.1,
Testcontainers 실제 PostgreSQL17.12 고정digest, Playwright1.65.2/Chromium159.
전용 Rootless Docker와 사용자 캐시의 폰트/라이브러리를 사용했고 시스템 패키지·운영 DB는 변경하지 않았다.

- 서버: `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain`
  (DOCKER_HOST 및 Testcontainers host/socket override를 기존 전용 환경에 지정).
- 프론트: frontend에서 `npm ci`, `npm test`, `npm run typecheck`, `npm run lint`, `npm run build`.
- 실제 브라우저: `python3 backend/scripts/verify_auth_e2e.py` (Docker·사용자 Chromium 폰트/라이브러리 환경).
- 모의 반응형: frontend `npm run test:browser -- --workers=1`.
- 문서: `python3 scripts/validate_docs.py`, `python3 -m unittest discover -s scripts/tests -v`.

## 실제 결과·실패와 보완

- 16:24~16:26 통합 기준 전체 서버227건 clean test bootJar 성공74초, Node4+Vitest43 성공.
- 신규 API 첫 테스트는 잘못된 취소 주체 fixture가 DB CHECK를 위반해 실패했다. 본인 취소 규칙에 맞춰 고친 뒤 기능 부재404 대200 실패를 확인했다.
- API 입력/경계/조회/권한37건을 추가했다. 예상 밖 SQL오류503을500으로 구분하는 회귀도 RED→GREEN 확인했다.
- DB중지 검사의 Order999가 미지정 테스트보다 먼저 실행돼 나머지 연결이 실패한 전체 실행은 성공으로 기록하지 않는다.
  중지 검사를 마지막 OrderMAX로 옮긴 뒤 전체 서버264건(기존227+신규37) 성공89초, 실패/오류/skip0·실행JAR 생성.
- 프론트는 모듈 부재 RED 이후 첫21/24 성공. 나머지는 테스트의 staleTime0과 실제앱30000 불일치/비동기 캐시 알림 대기 및 option과strong 중복 탐색을 바로잡았다.
  Node4+Vitest67·타입·린트·빌드 성공. 중간 잘못된 USER→ADMIN test cast와 effect 동기 setState lint는 보완 후 재실행했다.
- 실제 E2E 첫 실행은11성공·신규desktop/mobile2실패: 정렬의 getByLabel exact 탐색 timeout. 실제 접근성 트리에 combobox '정렬'을 확인해 역할/이름 탐색으로 교정했다.
  승격 후 기존 세션 철회 확인도 명시적으로 거친 뒤 로그인한다. 제품 검색·페이지까지는 첫 실행에서도 확인됐지만 전체 성공으로 세지 않는다.
  보완 후13건 성공40.0초·예약 최종2행/회원2명 확인.
- 같은 조건 검색이 staleTime 캐시만 재사용하는 문제를 새 회귀1건 RED로 확인해 exact query 무효화를 보완했다.
  Node4+Vitest68·타입/린트/빌드 성공. 이 보완 후 브라우저 재실행에서 임시PG가 실행 도중 종료되어 실패했다.
  컨테이너는Exit255/OOMKilled=false, PG로그smart shutdown/administrator command이며 cgroup OOM·PID실패 기록은0이었다.
  종료 요청의 호출 주체는 확인하지 못했다. 이후 실패를 성공으로 세지 않고 실행기를 중단해 임시 자원을 정리한 뒤 동일 소스를 새 DB에서 재실행해13건 성공(실제 시간은 아래 최종 제출 기록)·예약 최종2행/회원2명을 확인했다.
- 별도 임시 DB, 가상12룸·35,040예약의 실제 SQL EXPLAIN ANALYZE: 룸 하루8행 반환1.303ms, 기존 reservations_room_id_index 2회 사용.
  전체90일 검색 첫20행 반환8.113ms·순차 스캔. 새 인덱스 없음. 작은 가상 데이터의 단발 측정이며 부하 성능 보장이 아니다. 임시 컨테이너 정리 완료.

## 미실행·남은 위험

상대 승인·선행 병합·실제 학교 SSO/Windows/운영 HTTPS·A08/A06/A10 제품 연동·운영 배포는 별도다.
실제시간·200인시 준수·공동 승인 완료를 허위 기록하지 않는다. 기존 개인 checkout·미커밋 초안·미리보기·DB를 보존한다.
Gradle10 예정 제거/테스트 JVM CDS/Playwright 색상 환경변수 경고는 오류·skip 성공으로 숨기지 않는다.
