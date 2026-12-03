# StudyRoom 시스템 구조·기술 호환성
A01 결정안 반영 / 최종 문서 PR 리뷰 대기 / 확인일 2026-12-03. A01 설계 문서이며 앱을 생성하지 않았다.

## 구조와 책임
```mermaid
flowchart LR
    B[브라우저] --> N[Nginx HTTPS 동일 출처]
    N -->|정적 파일| F[React 빌드]
    N -->|/api/v1| S[Spring Boot 모듈러 모놀리스]
    S --> D[(PostgreSQL 17)]
```
개발은 Vite API 프록시. 운영은 Nginx가 SPA 정적 파일과 API 프록시를 제공한다.
backend/frontend는 별도 디렉터리·컨테이너, 단일 Git 저장소·단일 백엔드 인스턴스로 시작한다.
프론트 컨테이너는 Nginx 정적 파일 제공을 맡을 수 있고 백엔드/DB는 내부 네트워크로 분리한다.
운영 HTTPS 인증서·배포 호스트·복구 절차는 A12에서 확정하며 현재 배포되지 않았다.

백엔드 Controller(HTTP/DTO) → Service(트랜잭션·정책) → Repository(JPA/필요 SQL) → PostgreSQL.
Entity를 외부 반환하지 않는다. 공통 잠금 진입점은 순환 의존 없이 명시하고 feature가 개별 우회하지 않게 한다.
프론트는 TanStack Query로 서버 상태·변경 후 캐시 무효화, 일반 UI 상태는 React 기본 기능 사용.
폼은 React Hook Form/Zod, 초기 별도 전역 상태 라이브러리는 도입하지 않는다.
세션·로그인 제한은 초기 단일 서버의 상태라는 한계를 문서화한다. 재시작 시 세션은 종료될 수 있다.
권한 변경의 기존 세션 철회는 DB security_version 대조로 명령/서버 프로세스 간 동기화한다(D08).

## 채택 스택
| 영역 | 결정 |
|---|---|
| 서버 | Java 21 LTS, Spring Boot 4.1.x 안정판, MVC, Security, Data JPA/Hibernate, Jakarta Validation |
| 빌드·DB | Gradle Wrapper, PostgreSQL17, Flyway, ddl-auto=validate |
| API | OpenAPI3.1, springdoc WebMVC Swagger UI, DTO camelCase·문자열 BIGINT |
| 화면 | Node24 LTS, React19, TypeScript, Vite, Router, Query, Hook Form, Zod, Tailwind, ESLint, Prettier, npm |
| 테스트 | JUnit, Mockito, Spring Boot Test, MockMvc, Testcontainers, Vitest, Testing Library, Playwright |
| 운영 | Docker/Compose, GitHub Actions, Nginx, HTTPS |

## 현재 머신의 실제 상태
| 도구 | 실제 확인 |
|---|---|
| Node / npm | v24.22.2 / 11.19.1 |
| Java / Gradle | 미설치, Wrapper도 아직 없음 |
| PostgreSQL CLI / Docker | 미설치 |
| 앱 의존성 | backend/frontend·build.gradle·package.json 없음, 실제 의존성 해석/빌드 미실행 |
| GitHub CLI | 2.106.0, raccoon0120-swj 로그인 확인. 토큰은 저장소/Git에 포함하지 않음 |

## 공식 자료·메타데이터 확인과 A02 고정 절차
사용자 결정은 4.1.x이다. 최신 메이저가 따로 있어도 임의로 4.2로 올리지 않는다.
[Spring Boot4.1 요구사항](https://docs.spring.io/spring-boot/4.1/system-requirements.html)은 4.1.3 안정판과
Java17 이상·Gradle8.14 이상 8.x 또는9.x 지원을 표시한다. Java21은 이 범위에 든다.
[4.1.3 BOM](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-dependencies/4.1.3/spring-boot-dependencies-4.1.3.pom)을
실제 읽어 Security7.1.3·Hibernate7.4.15.Final·Flyway12.4.0·Framework7.0.11을 확인했다.
이들은 수동으로 따로 최신화할 대상이 아니라 Boot BOM에 맞출 의존성이다.

[springdoc 호환표](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot)는
Boot4.1.x에 springdoc3.1.x~3.2.x를 제시한다. 3.2.1 WebMVC UI POM 조회는 성공했다.
A02 후보는 Boot4.1.3 + springdoc3.2.1 + Java21 + 호환 Gradle Wrapper다. 아직 실제 빌드로 검증한 조합은 아니다.
Flyway PostgreSQL 전용 모듈, btree_gist 확장 권한, Hibernate/DB 제약 인식도 실제 해석·기동으로 확인한다.

[Node 릴리스](https://nodejs.org/en/about/previous-releases)에서 24는 LTS다.
[Vite 가이드](https://vite.dev/guide/)와 [npm Vite 공식 패키지 메타데이터](https://registry.npmjs.org/vite/latest)를
확인했다. 조회 시 Vite8.4.1의 Node 요구는 ^20.19.0 또는 >=22.12.0이며 설치된 Node24.22.2는 범위에 든다.
[React Router 메타데이터](https://registry.npmjs.org/react-router/latest)의 조회값8.5.3은
React/ReactDOM >=19.2.7을 요구했다. 따라서 React19라는 메이저만 맞추고 19.2.0을 고정하면 peer 조건을 위반한다.
A02에서 React19 계열의 호환 안정 패치와 react-dom을 맞추거나 호환 Router 안정판을 선택한다.
Query5.108.4·HookForm7.92.0 조회값은 React19를 peer 범위로 포함했다. 전체 프론트 의존성 호환을 검증한 것은 아니다.

1. A01 승인 후 설치·초기 설정 이슈에서 Java21/Node24·PG17·Boot4.1의 안정 패치를 재확인한다.
2. Wrapper 버전·체크섬·Java toolchain, Boot 플러그인/BOM·springdoc 버전을 명시해 고정한다.
3. npm peer/engine·ReactDOM·@types 조합과 Tailwind/Vite 플러그인, Vitest/Playwright 지원을 확인한다.
4. package-lock·공유 Wrapper를 커밋하고 npm ci·Gradle 의존성 해석/빌드·OpenAPI3.1·실제 PG 테스트를 실행한다.
5. Snapshot/Alpha/Beta/RC·동적 latest 의존성 금지. A01의 조회값은 후보 증거이며 A02 설치 완료 기록이 아니다.

## 디렉터리 계약
```text
backend/  frontend/  docs/  .github/workflows/
compose.yaml  .env.example  .gitignore  README.md
```
서버 예정 패키지: auth, member, room/query, room/admin, availability, reservation/create,
reservation/mine, reservation/cancel, admin/reservations, closure, audit, common.
화면 예정 경로: app, shared, features/auth, rooms, availability, booking, my-reservations,
features/admin/rooms, reservations, closures (하위 기능들은 features 아래에 둔다).
A01에서는 경로 계약만 정하고 실제 서버/프론트 골격·컨테이너·CI를 생성하지 않는다.

## 보안·배포 경계
환경변수와 GitHub Secrets 사용, 공개 PR에 운영 비밀값 제공 금지. 최소 Actions 권한.
Session cookie와 CSRF·인증/권한은 [요구사항](requirements.md), audit/제약/세션 철회는 [DB 설계](erd.md).
프록시 뒤 클라이언트 IP는 신뢰하는 Nginx에서만 전달받는다. 임의 X-Forwarded-For를 신뢰하지 않는다.
마이크로서비스·Redis·Kafka·Kubernetes·운영 자동 배포는 MVP 제외.
