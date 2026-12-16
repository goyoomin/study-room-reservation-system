# StudyRoom 협업·담당·선행 계약
A01 결정안 반영 / 최종 문서 PR 리뷰 대기. PDF의 A01~A13 담당과 각100시간 계획 유지.

## 역할·원래 예상 시간과 선행 관계
표의 원진/유민 시간은 PDF의 예상값이며 실제 시간이나 기여 완료가 아니다.
| ID | 주 담당 / 리뷰 | 원진h / 유민h | 선행·파일 분리 |
|---|---|---|---|
| A01 기획·공동 설계 | 공동, 송원진 초안/고유민 검토 | 6 / 6 | 없음. API/ERD는 순차 편집 |
| A02 실행 골격 | 공동, 서버 원진/화면 유민·상호 리뷰 | 5 / 5 | A01 승인. 공통 스키마·잠금 계약·최소 CI 선행 PR 준비 |
| A03 회원·로그인 | 송원진 / 고유민 | 12 / 3 | A02. auth/member, features/auth |
| A04 룸 목록·상세 | 고유민 / 송원진 | 3 / 12 | A02. room/query, features/rooms; A03과 병렬 |
| A05 가용성 | 송원진 / 고유민 | 10 / 3 | A04·시간 정책·공통 예약/제한 schema와 A07 계약. availability 경로 |
| A06 룸 운영 | 고유민 / 송원진 | 3 / 10 | A03/A04·공통 잠금, room/admin; A05와 경로 분리 |
| A07 예약 생성·중복 | 송원진 / 고유민 | 17 / 5 | A03/A05. 공통 모델·잠금 설계는 앞당겨 공동 확인 |
| A08 내 예약·취소 | 고유민 / 송원진 | 5 / 15 | A03·A07 계약, 최종 연결은 A07 공통부 병합 후 |
| A09 운영 예약 현황 | 송원진 / 고유민 | 10 / 3 | A03/A07, admin/reservations; A10과 병렬 |
| A10 운영 제한 | 고유민 / 송원진 | 3 / 10 | A06/A07 계약, closure; 공통 잠금·schema 준수 |
| A11 통합·회귀 | 공동, API/경합 원진·화면E2E 유민·교차 검증 | 10 / 8 | A03~A10 |
| A12 Docker·CI·배포 | 공동, 서버/DB 원진·화면/Actions 유민 | 8 / 6 | A02부터 기반, 전체 검증은 A11 후 |
| A13 문서·공개 | 공동, ERD/서버 원진·README/화면 유민 | 8 / 4 | A11/A12, 상대 시연 |
| 합계 | 각자 기능4개 주 담당·전 영역 경험 | 100 / 100 | 팀200인시 |

기존 순번 중 A05가 A07/A10 최초 테이블 생성에 의존하는 문제를 공통 schema PR 선행으로 해소한다.
A07의 담당을 바꾸지 않고 잠금/예약 모델 **계약**만 A01/A02에서 먼저 확정한다.
A08/10은 서로 다른 디렉터리를 쓰되 공통 Entity/잠금 진입점 변경은 먼저 별도 PR로 통합한다.
BCrypt 바이트·권한명령/세션철회·감사·rate-limit·배타제약 추가로 예상 시간을 넘길 수 있어 실제 구현 전 재산정한다.
역할을 바꾸거나 100시간을 지켰다고 허위 기록하지 않는다.

## 주차 목표 (시작일 미정·PDF 유지)
| 주차 | 각자h | 송원진 | 고유민 | 공동 |
|---|---|---|---|---|
| 1 | 12 | A01 정리·A02 서버 기반 | A01 검토·A02 React | 정책·기본 schema/잠금 계약·최소 CI 계획 |
| 2 | 12 | A03 | A04 | 실행·인증 계약 교차 확인 |
| 3 | 13 | A05 | A06 | A03/04 통합 |
| 4 | 13 | A07 | A08 초안·A07 리뷰 | 공통부 먼저 병합 |
| 5 | 13 | A09·A08 리뷰 | A08 완료·A10 초안 | 취소·재예약·권한 통합 |
| 6 | 13 | A09 완료·API 회귀 | A10 완료·화면 E2E | 기능 동결 후보 |
| 7 | 12 | A12 서버/배포 | A12 화면/CI | A11 수정·배포 리허설 |
| 8 | 12 | ERD·경합·복구 | README·데모 | A13·최종 회귀·서비스 시연 |

매주20~30분 예상/실제 시간·막힘·잔여 난이도를 확인한다. 주15h 초과 또는 잔여 예상20% 이상 차이가 나면
다음 작은 작업 재배정을 협의하고 실제 담당/리뷰어를 이슈에 갱신한다. 추가 보안 때문에 필수 테스트를 생략하지 않는다.

## 공통 파일 조율
| 대상 | 취합 담당·순서 |
|---|---|
| API/ERD | 송원진 초안 → 고유민 검토 → 공동 승인 → 기능 연결 |
| Flyway 번호·백엔드 의존성 | 송원진, 이슈에서 번호 예약·변경 영향 기록 |
| package.json/lock·공통 라우터/UI | 고유민, 의존성 추가·라우터 연결은 작은 PR로 순차 |
| 예약 공통 모델/잠금 | A07 송원진 초안 → 고유민 검토 → 먼저 dev PR → A08/A10 연결 |
| Docker/CI | 서버/compose 송원진 먼저 → 화면/Actions 고유민, 같은 파일 시간 예약 |
| README | 고유민 취합, 각자 문서 초안 분리 후 PR |

변경 전에 파일·시작/종료 예상·선행 PR을 기록한다. 적용된 Flyway 수정 금지, 새 migration 사용.
잠금 파일은 충돌 조각을 임의 조합하지 말고 해당 패키지 관리자로 재생성·검증한다.

## 브랜치·리뷰·병합
- main=최종 안정, dev=통합, 최신 origin/dev에서 wonjin/feature-<기능>, yumin/feature-<기능> 생성.
- 기능 → dev: Squash Merge, dev → main 릴리스: Merge Commit. 필요한 main → dev 동기화는 별도 PR.
- main/dev 직접 push 금지, 상대1인 승인·필수 CI·리뷰 스레드 해결·최신 대상 반영 후 재검증·수정 후 재승인.
- 보호 규칙은 관리자 고유민과 실제 차단을 시험한다. 관리자 우회·강제 push 금지. 이번 A01에서 설정하지 않는다.
- 충돌은 양쪽 의도를 확인해 개인 브랜치에서 해결 → 관련 테스트 → PR 재리뷰. 타인 변경 덮어쓰기 금지.
- 커밋 Conventional Commits, 실제 사람의 Git 신원만 사용. AI 공동 작성자 추가 금지, 사람의 실제 기여는 보존.
- 리뷰/대상 코드 실제 확인 → 타당성 판단 → 수정·실행 검증 → 댓글별 결과/미수정 근거 초안.
  외부 답신은 해당 팀원이 내용·대상을 승인한 뒤 게시한다. 승인 대행/미실행 성공/허위 확인 금지.

## CI·기록
### A01 문서 PR의 현재 검사
- a01-docs: OpenAPI3.1·필드/오류/상태 계약·정상/오류 요청16건·로컬 문서 링크·PR 경로 회귀 테스트7개.
- source-policy: 실제 GitHub PR 이벤트로 같은 저장소인지, 개인기능→dev/dev→main/main→dev 경로인지 검사.
- 실행 명령과 의존성은 scripts/requirements-docs.txt, scripts/validate_docs.py, scripts/check_pr_source.py,
  scripts/tests/ 및 .github/workflows/a01-docs.yml에 보관한다. 테스트 관련 설정·검사 코드만 추가한다.
- 경로 필터/조건 없이 dev/main 대상 PR에서 실행, 읽기 전용 권한·운영 Secrets 미사용.
- 문서 PR 병합 전: 위 두 검사 **실제 GitHub 실행 성공** + 상대승인 + 공동확인 항목 합의 + 최신변경 재검증.
  로컬 성공만으로 GitHub CI 성공으로 쓰지 않는다. 문서/PR경로 검사 성공은 제품 기능 검증 성공이 아니다.
- dev 보호는 확인 당시 활성, required checks는 비어 있었다. 관리자 고유민이 최초 실행 후
  a01-docs/source-policy를 필수검사로 등록하고 실패 시 병합 차단을 확인해야 한다. 이 작업에서 보호설정은 바꾸지 않는다.

### A02 이후 제품 검사 도입
- backend-test: 컴파일·단위·기본 API 테스트.
- frontend-check: ESLint·타입·Vitest·프로덕션 빌드.
- integration-test: 실제 PG 통합·필수 Playwright E2E.
- source-policy: 개인 기능→dev, dev→main, 명시한 main→dev 동기화 예외만 허용.
- A02부터 실행골격이 생기면 backend-test/frontend-check를 실제 빌드·테스트로 도입하고,
  실제 DB·핵심 E2E가 구성되면 integration-test를 추가한다. 미구현 검사를 빈 성공job으로 만들지 않는다.
  존재하는 기능에 맞는 최소 검사 도입, A12에 전체·배포 재현 확대.
  조건/경로로 필수 job을 건너뛰어 성공으로 간주하지 않는다. 앱이 없는 A01은 문서 검사와 제품 CI를 구분한다.
- 공개 PR 비밀값 제공 금지, 최소 Actions 권한. 검증된 main을 Docker Compose로 수동 배포, 자동 운영 배포 후순위.
- 필수 검증 미확인/실패는 병합 보류. 실제 명령·환경·SHA·시각·결과·남은 위험 기록.

## 로컬 AI 지침·스킬
AGENTS.md/CLAUDE.md와 변형·도구 개인 설정·실제 env는 .gitignore 제외. 공유 규칙은 이 문서에서 관리한다.
로컬 지침은 이 문서/요구사항/API/ERD/테스트 계획을 먼저 읽게 하며, 새 세션마다 읽은 경로·브랜치·범위를 확인한다.
Git 무시 파일은 clone·원격 AI에 전달되지 않으므로 각자 생성·대조한다. 영구 기억을 보장한다고 하지 않는다.
이미 추적된 지침이 있으면 목록/영향/백업/추적해제 계획부터 보고하고 임의 삭제하지 않는다.

2026-12-03 확인: [codex-skill-kit-anywhere](https://github.com/raccoon0120-swj/codex-skill-kit-anywhere)는 PUBLIC·조회 가능.
현재 환경의 skill-kit-kch 제공 목록에서 brainstorming/writing-plans/api-design/database-migrations/
test-driven-development/systematic-debugging/verification-before-completion/requesting-code-review/
receiving-code-review/accessibility/frontend-design/git-master의 SKILL.md 존재를 확인했다.
이번 문서 작업에서는 brainstorming/codebase-explorer/api-design/database-migrations/verification-before-completion과
환경 접근 안내를 실제 읽었다. 나머지는 존재 확인만 했으며 호출·실행했다고 주장하지 않는다.
파일 존재는 모든 외부 의존성의 실행 가능성·다른 PC의 인식을 보장하지 않는다. kit/tmux 같은 외부 도구는
사용 전에 개별 확인, 기존 설치 덮어쓰기·계정/인증/메모리 복사 금지. 이번에는 추가 스킬을 설치하지 않았다.
AI가 제안한 변경도 실제 담당자가 이해·검증한다. 비밀값은 지침/로그/PR에 남기지 않는다.

## 프로젝트 설명 기준
프로젝트 소개·문서·PR·외부 설명은 서비스 기능, 사용자 문제 해결, 운영 품질을 중심으로 작성한다.

### A03 공통 파일 영향 기록 (2026-12-07)

송원진의 A03 개인 브랜치에서 인증 연결에 필요한 보안 설정·App·프론트 의존성/lock/검사 설정을 변경한다.
PR #8의 공개 룸 GET 허용 및 Query5.108.4/Zod4.6.7/Vitest5.1.2 등 버전을 맞췄으며 룸 구현은 포함하지 않는다.
React Hook Form7.92.0과 Playwright1.65.2를 추가한다. 고유민의 공통 파일 취합 역할은 유지한다.
두 PR을 합칠 때 App의 QueryClientProvider를 하나만 유지하고 룸·인증 라우트를 함께 보존한다.
lock 충돌은 npm으로 재생성한 뒤 전체 검사를 수행한다. 자동 병합 가능 상태만으로 검증 완료라 판단하지 않는다.
루트 README는 오래된 A01 단계 표시와 실행 링크만 갱신하며 고유민의 문서 취합 역할을 유지한다.
송원진 관리 파일인 Compose DB 오류 로그 설정도 개인정보 노출 방지를 위해 보완한다.
기존 dev DB·실행 서버에 적용하거나 재시작하지 않고 임시 Compose 프로젝트로 검증한다.
A03 추가분은 2026-12-07 작업 중이며 종료 시각·실제 검증 결과는 [검증 기록](test-results/a03-auth.md)에 남긴다.
공동 승인·상대 환경 재현이 완료되었다고 기록하지 않는다.

### A03 리뷰 반영·최신 dev 통합 (2026-12-15)

고유민의 PR #10 리뷰에 따라 오류 응답의 `type` 누락을 실제 HTTP로 재현한 뒤 공통 작성기를 보완했다.
PR #8·#15가 병합된 dev `243af0b`를 개인 브랜치에 반영하고 보안 설정·README·App·package/lock·Vitest 충돌을 해결했다.
공개 룸 GET과 인증/CSRF/세션 철회 규칙, 단일 QueryClientProvider와 양쪽 라우트, TS/TSX 테스트를 함께 유지한다.
프론트 잠금 파일은 최신 dev를 기준으로 npm으로 재생성하며 기존 고정 패키지는 유지하고 A03의 React Hook Form만 합친다.
룸 화면 모의 응답은 새 `/auth/me` 요청과 분리하며 기존 룸 단언을 보존한다.
공개 가용성 GET을 차단하던 과거 골격 검사는 보호 대상인 운영 API의 미인증 차단 검사로 바꾼다.
격리된 E2E DB에만 가상 룸을 넣어 인증·룸 이동을 데스크톱과 모바일에서 검증한다.
상세 결과는 [검증 기록](test-results/a03-auth.md)에 기록한다. dev/main 직접 push·병합·기존 서버 재시작은 수행하지 않는다.

### A07-3 공통 파일 영향 (2026-12-15)

[이슈20](https://github.com/goyoomin/study-room-reservation-system/issues/20)에 예약 Entity 생성/읽기·Repository/DTO·
룸→회원 잠금·프론트 booking/RoomDetail/availability 연결·브라우저 실행기의 영향을 기록했다.
기존 PG 드라이버의 compile 노출과 lock 구성 범위 추가도 별도 댓글로 기록했다. 버전·Flyway는 유지한다.
A08의 조회/취소 담당은 고유민이고 A07은 생성 모델/응답만 제공한다. A08/A09 캐시는
['reservations'] / ['admin','reservations'] 접두사 무효화와 연결하도록 해당 구현 때 검토한다.
선행10/12/17/19가 미병합이라 새 PR은 초안이며 최신 dev 동기화/회귀와 상대 승인이 남아 있다.

### A09 운영자 예약 검색 공통 영향 (2026-12-15)

송원진이 [이슈22](https://github.com/goyoomin/study-room-reservation-system/issues/22)에 착수 전 영향을 기록했다.
미병합 선행PR21은 원본 커밋/기여를 보존해 개인 통합하고 초안PR로 제출한다. ADMIN 조회 API/DTO와 화면을 별도 경로에 추가한다.
App의 `/admin/reservations` 라우트, ADMIN 메뉴, 실제 브라우저 실행기와 모바일 testMatch만 공통 연결한다.
공통 라우터/UI 취합은 고유민으로 유지하고 A08/A06/A10 쓰기 경로·공통 Entity·스키마·Flyway·의존성/lock은 바꾸지 않는다.
쿼리 캐시는 ['admin','reservations',회원ID,필터]이며 A07의 접두사 무효화와 연결한다. 세션 철회/권한 회수 시 결과와 캐시를 폐기한다.
E2E 가상 운영자 생성은1회로 공유하되 대상 회원은 테스트마다 별개이며 실제 사용자·운영 권한을 변경하지 않는다.
A09 구현·검증은 상대 승인/선행 병합과 별도이고 상세 [안내](admin-reservations.md)·[검증 기록](test-results/a09-admin-reservations.md)을 따른다.

A09 최종 검토 보완으로 공통 auth/session.ts·auth/api.ts의 auth/me 세션 관찰과 AbortSignal도 연결했다.
화면이 닫힌 후 개인정보 캐시 제거·이전 요청 취소·새 로그인 캐시 보존을 검증했고, 수정 전 이슈22에 영향을 갱신했다.

### 로그인 영역 정렬 보완 (2026-12-15)

사용자의 화면 지적에 따라 송원진 개인 A09 브랜치에서 공통 auth.css의 인증 영역 좌우 정렬·모바일 여백만 보완한다.
최대 너비만 지정해 데스크톱 왼쪽에 붙고375px에서는 여백이 없는 현상을 실제 브라우저로 확인했다.
고유민의 공통 UI 취합 역할을 유지하며 로그인/회원가입/내 계정의 세 너비를 확인한다. 인증 로직·DB·의존성 변경은 없다.
### A05 PR19 선행 동기화 (2026-12-15)

[이슈18](https://github.com/goyoomin/study-room-reservation-system/issues/18)에착수전영향을기록했다. 송원진의별도개인공간에서
PR10최신886cdcd/dev243 및PR12최신ceaf858을원본merge하고공통충돌8파일을양쪽비교해해결했다.
기존에같은조합을검증한개인통합foundation adade3c의해당파일내용만재사용했다. A07예약생성/A09기능은가져오지않았다.
룸·가용성/인증라우트·Provider·보안·Problem·세션수정·실제양쪽브라우저시나리오와모의회귀를유지했다.
공통UI취합은고유민으로유지하며기존미리보기와원본localbranch는보존한다. 검증후기존PR19출발브랜치에강제없는fast-forward push만한다.
로그인중앙정렬CSS만최소반영하고공통의존성버전·Flyway/스키마는바꾸지않는다. 선행승인병합대기초안유지.

### A12-1 백엔드 컨테이너 공통 영향 (2026-12-16)

송원진이 착수 전에 [이슈24](https://github.com/goyoomin/study-room-reservation-system/issues/24)에 범위와 공동 파일 영향을 기록했다.
A12의 서버/DB 기반만 진행하며 A02부터 기반 작업이 가능하다는 기존 선행 관계를 따른다.
미병합 PR23/최신PR19의 원본 작성자·커밋을 보존해 개인 브랜치에 통합하고 초안 PR로 제출한다.
E2E/RoomDetail/Playwright는 예약·운영자 기능을 보존하고, RoomQuery는 양쪽 운영자 경로401을 보존했다.
lock는 최신 PR19 전체 버전을 사용한다. 의존성 버전·스키마/Flyway·라우터의 신규 변경은 없다.

공동 compose.yaml에는 선택적 app 프로필의 backend만 추가하며 기본 DB 단독 실행과 기존 DB 정의는 유지한다.
.env.example에 이미지 태그·개발 Secure 쿠키 안내를 추가하고 backend-test에 실제 이미지/장애 검사를 연결한다.
고유민의 프론트/Actions 취합·공통 UI 역할은 유지한다. 컨테이너 이미지·JRE 선택·실행/검증은 [안내](backend-container.md)와
[실제 결과](test-results/a12-backend-container.md)에 기록한다. 프론트 이미지·Nginx·HTTPS·운영 배포는 후속 공동 범위다.
검증은 무작위 프로젝트와 가상 데이터로 수행하며 기존 개발 DB/미리보기 자원과 분리한다.
선행 PR의 상대 승인·실제 dev 병합 이후 전체 동기화/회귀가 필요하고 A11/A12 전체 완료로 표시하지 않는다.

### A11-1 API 계약 회귀 사전 기반 (2026-12-16)

송원진이 [이슈26](https://github.com/goyoomin/study-room-reservation-system/issues/26)에 착수 전 범위/공동 파일 영향을 기록했다.
A11의 API/경합 담당 범위에서 현재 구현10개 API의 응답 계약 자동 검증을 먼저 준비한다.
전체 A11은 A06/A08/A10과 선행 PR의 실제 통합 뒤 수행한다. 미구현10개는 NOT_IMPLEMENTED로 명시하며 담당 재배정은 없다.
최신 dev243에서 개인 브랜치를 만들고 PR25/head51ee의 원본 작성자/커밋을 보존해 통합한다. 새 PR은 dev 대상 초안이다.
backend-test에 기존 Python 고정 검사 도구/응답 단위 검사/실제 HTTP 계약 검사를 연결한다.
API/ERD 초안 취합 원진·검토 유민, 공통 Actions 취합 유민 역할을 유지하고 변경은 PR로 검토한다.
Java/npm 의존성·Flyway·서비스 정책·프론트 공통 파일은 수정하지 않는다.
로컬 Docker 중단으로 단위/문서 검사는 로컬, 실제 PG/HTTP는 격리된 CI에서 검증한 결과를 구분한다.
[실행 설명](api-contract-regression.md)과 [결과 기록](test-results/a11-api-contract.md)을 따른다.

### A12-2 백업·복원 리허설 공통 영향 (2026-12-16)

송원진이 착수 전 [이슈28](https://github.com/goyoomin/study-room-reservation-system/issues/28)에 범위를 기록했다.
서버/DB 담당으로 자기 UUID DB 두 개에서 논리 백업·복원과 복원 후 JAR/API·무결성을 검사한다.
backend/scripts에 검증기/파일 처리 검사, backend-test에 실제 복원 단계를 추가하고 별도 실행/결과 문서를 작성한다.
고유민의 프론트/Actions 취합 역할은 유지하며 실제 승인과 공동 파일 검토는 PR로 진행한다.
최신 dev8b와 미병합 PR27f908의 원본 커밋을 개인 브랜치에 보존해 통합하고 dev 대상 초안 PR로 제출한다.
앱/프론트/API/Flyway/의존성 버전·서비스 정책은 변경하지 않는다. A06/A08/A10·운영 복원/배포는 이번 범위 밖이다.
[복원 설명](db-recovery.md), [검증 결과](test-results/a12-db-recovery.md)를 따른다.
