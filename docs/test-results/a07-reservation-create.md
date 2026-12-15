# A07-3 예약 생성 검증 기록

작성·실행 송원진. 기준 origin/dev243af0b, 브랜치 wonjin/feature-a07-reservation-create.
선행 PR #10/#12/#17/#19는 개인 브랜치에 원본 커밋/작성자 보존 merge했으며 상대 승인·dev 병합 완료로 표시하지 않는다.
API 제품9909a5a, 실제 DB 경합/오류 보완2052963. 화면 제품 SHA와 최종 검토 결과는 후속 문서 커밋에서 고정한다.

## 환경

2026-12-15 UTC, Linux ARM64/Jupyter, Java21.0.13.1+2/Gradle9.9.3/Boot4.1.3,
Node24.22.2/npm11.19.1, 전용 Rootless Docker29.6.2/Compose5.2.0,
PostgreSQL17.12 고정 digest, Playwright1.65.2/대응 Chromium159.
Docker 접속과 Chromium 의존성·폰트는 사용자 캐시/로컬 환경변수로 지정했다. 시스템 패키지·운영 DB는 변경하지 않았다.

## 실제 실행 결과

| 시각 UTC | 명령/검사 | 실제 결과 |
|---|---|---|
| 04:45경 | 선행 통합 기준 `clean test bootJar`, frontend npm ci/test/typecheck/lint/build | 성공. 선행 통합 adade3c |
| 04:47~04:48 | 실제 PG HTTP 생성 테스트 | 구현 전201 불일치 실패 → API 구현 후 성공, 입력/시간/권한 포함29건 성공 |
| 04:49~04:51 | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | 211건 성공, 실패/오류/skip0, JAR 생성 |
| 04:53~04:56 | 실제 PG 경합·INSERT 제약·DB 실패 테스트 | 44건 중 처음3건 실패 → 구조화 PG 제약 판정과 일시 오류 구분 보완 후44건 성공 |
| 04:56~04:58 | 지연 commit 실패 검사 및 전체 `clean test bootJar` | 지연 실패500·최종 DB0행 확인, 전체227건 성공, 실패/오류/skip0·JAR 생성 |
| 05:00~05:05 | frontend `npm test`, `npm run typecheck`, `npm run lint`, `npm run build` | 모듈 부재 실패를 본 뒤 구현. 최종 Node4+Vitest40 성공, 타입·린트·빌드 성공 |
| 05:05경 | `python3 backend/scripts/verify_auth_e2e.py` | 실제 PG/JAR/Vite/Jupyter경로/Chromium desktop·mobile11건 성공27.0초. 예약 전용룸 최종 ACTIVE2건·회원2명, 중복 추가 저장 없음 |
| 05:06경 | `npm run test:browser -- --workers=1` | 모의 API의 320/375/1280px 룸 목록·상세6건 성공2.4초 |

중간 TypeScript 생성자 문법이 기존 erasableSyntaxOnly와 충돌한 것은 명시 필드 대입으로 수정한 뒤 타입 검사를 재실행했다.
Gradle10 예정 제거·테스트 JVM CDS·Playwright 색상 환경변수 경고는 남아 있으며 오류/skip으로 숨기지 않는다.

## 검증한 동작

- 실제 세션/CSRF, 본인 ID 강제, ADMIN도 같은 정책, 문자열 BIGINT·오프셋·unknown/coercion 필드 거절.
- 서버 공통 정책·Clock, 인접/겹침·기본/마지막날·최대 길이, 비활성·없는 룸·정원·취소/해제 제외.
- 같은 룸2/10 HTTP 동시 요청에서201 정확히1, 나머지409, DB 활성1행/겹침0.
- 다른 회원·다른 룸 병렬 성공, 같은 회원 다른 룸은201 하나/회원409 하나.
- 실제 pg_blocking_pids로 잠금 대기를 관찰한 뒤 시간/룸 상태/정원/제한 변경 commit → 최신 값 재검증.
- 실제 행 잠금 timeout503. 예약 INSERT 전 테스트 전용 trigger가 다른 활성행을 넣어 실제 룸/회원 배타 제약을 위반시켰을 때409와 전체 rollback0행.
- 지연 제약 trigger로 commit을 실패시켜 거짓201·부분 저장이 없음을 확인. 알려지지 않은 제약/예상 밖 DB 오류는500.
- 40P01 HTTP 분류는 테스트 전용 PostgreSQL 오류 trigger로 확인했으며 실제 데드락 재현은 기존 공통 잠금13건의 별도 검증이다.
- 기본/변경 정책의 연속 종료 시간, 인원·중복 클릭, CSRF/문자열 응답 검증,401/409, POST 응답 유실 시 자동 재전송 금지.
- 성공 후 정책 날짜 갱신에도 결과 보존·로그아웃 후 폐기, 실제 DB의 예약 완료·중복409·가용 슬롯 제외·375px 화면.

## 남은 경계

잠금 하의 상태/정원/제한 경합은 A06/A10 HTTP API가 아니라 해당 쓰기 계약을 지키는 별도 트랜잭션 fixture다.
A08 실제 조회/취소·A06/A10 실제 운영 API와의 전체 제품 경합, 운영 HTTPS·학교 SSO 경유·Windows 실기기는 미실행이다.
멱등키·예약 수정은 MVP 제외다. 응답 유실 시 확정/실패를 단정하지 않고 운영자에게 확인하도록 안내한다.
실제 개인정보 대신 가상 데이터와 격리된 DB를 사용했다. 기존 개발 DB·미리보기 서버를 보존했다.
독립 최종 검토·최신 head 원격 CI·상대 승인 상태는 제출 시 후속 기록하며, 운영 배포·PR 병합은 수행하지 않는다.
