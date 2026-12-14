# A05-3 API·화면 통합 검증

담당 송원진 / 상대 승인·선행 PR 병합 대기. 사용자 요청에 따라 실제 확인 가능한 화면을 연결했다.
검증한 구현 SHA: `d3086fd5f979b79c20968f268e2091b8b6cbe943`. 커밋 후 E2E7개를 다시 실행해18.3초 성공을 확인했다(UTC 확인 시각: 2026-12-14T08:27:40Z).

환경: Linux ARM64, Java21/Boot4.1.3/Gradle9.9.3, Node24/npm11, 실제 PG17.12,
Playwright1.65.2와 Chromium. 호스트 패키지·기존 개발 DB·실행 중인 기존 서버는 변경하지 않았다.

## 선행 통합과 기준 검증

개인 브랜치에서 PR #10·#8·#12를 원래 커밋·작성자를 보존해 반영했다.
App·보안·프론트 의존성/lock·Vitest·README 충돌을 해결하고 lock은 npm으로 재생성했다.
초기 회귀는 backend109개 중1개, FE18개 중5개가 실패했다.
기존 가용성 경로 401 기대는 A03에서 이미 공개된 경로여서 보호 운영 경로 검증으로 바꿨다.
룸 테스트는 추가된 auth/me 응답을 독립적으로 분리해 원래 룸 검증을 보존했다.
그 후 기준 backend109개·FE18개·Node4개 모두 성공했다.

## 실제 실행

| 검증 | 명령·방법 | 실제 결과 |
|---|---|---|
| API 테스트 우선 | `test --tests '*AvailabilityApiTest'` | 미구현 404 RED → 구현 후19개 GREEN |
| 전체 backend·JAR | `./backend/gradlew -p backend clean test bootJar --no-daemon --console plain` | 128개 성공, 실패·오류·skip0, 47초 |
| FE 테스트 우선 | 새 availability 테스트 | 모듈 부재 RED → 접근 이름 보완 후 GREEN |
| FE 전체 | `npm test` | Node4개 + Vitest28개 성공 |
| 타입·린트·빌드 | `npm run typecheck`, `npm run lint`, `npm run build` | 모두 성공, 검사 설정 완화 없음 |
| 실제 HTTP·DB·브라우저 | `python3 backend/scripts/verify_auth_e2e.py` | 7개 성공, 실패·skip0, 18.5초 |
| 긴 텍스트 | 이름50/위치100/설명1000 연속 문자로 실제 DB→목록→상세 | desktop/mobile2개 RED → CSS 보완 후 GREEN, 모바일320px |
| 선택 복원 오류 | 사라진 슬롯이 다시 열리는 모의 HTTP 응답 | 자동 재선택 RED → 선택 폐기 GREEN |
| 별도 미리보기 | 실제 가입→로그인→계정→로그아웃→룸상세→시간선택 | PASS, 375px/JS오류0, 화면·프록시API200 |

API 검사는 익명 조회, 정확한 큰 문자열 ID, 정책·서버 시각, 실제 활성 예약·제한 제외,
취소·해제 후22→26개 회복, 다일 제한에 의한 빈 결과, 비활성/없는 룸404,
날짜·ID 형식400/기간400, 실제 DB 중단503, 안전한 오류·no-store·개인정보 미노출을 확인했다.
FE는 날짜 변경·범위 제한·이전 응답 지연·빈 결과·404/503 재시도·선택 소멸/재등장을 검사했다.
E2E는 별도 관리자 JVM의 세션 철회와 기존 인증 desktop/mobile, 새 가용성 desktop/mobile,
최대 길이 텍스트 desktop/320px를 함께 검사했다.

실행에는 기존 전용 Docker 소켓과 Testcontainers 연결 설정을 사용했다.
브라우저에는 캐시의 런타임 라이브러리/폰트만 적용했다. 실행기가 만든 임시 자원은 종료 시 정리한다.
Gradle10 예정 제거·NO_COLOR/폰트 환경 등의 경고를 무경고 성공으로 기록하지 않는다.

## 한계와 남은 수용 조건

테스트용 모의 응답과 실제 DB·브라우저 실행을 구분한다. 실제 학교 SSO 경유 Windows 브라우저는
대신 조작하지 않았고, 사용자가 로그인한 Jupyter 접속 주소로 미리보기를 제공한다.
선행 PR 승인·최신 dev 반영과 통합 회귀는 아직 남아 있으며 새 PR은 초안으로 제출한다.
예약 생성/중복 쓰기 경합·취소/제한 변경 후 캐시 무효화는 해당 기능 구현 시 검증해야 한다.
현재 조회를 쓰기 무결성·예약 성공 보장으로 해석하지 않는다. [연결 계약](../a05-availability-ui.md).
