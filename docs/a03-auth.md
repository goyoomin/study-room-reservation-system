# A03 회원·세션 인증

송원진 구현, 고유민 수정 요청 반영 후 재검토 대기. A04 PR #8이 병합된 dev `243af0b`를 반영했다.
기본 DB V001~V004와 API 필드 계약을 유지한다. 인증 오류의 `type`을 명시하고 실제 HTTP 응답 필수 필드를 검증한다.

## API와 화면

- `/api/v1/auth/csrf`: 익명 세션과 X-CSRF-TOKEN 발급. 가입·로그인에도 CSRF가 필요하다.
- `/api/v1/auth/signup`: USER 생성·201, 자동 로그인 없음. 이름 경계 공백 제거, DB 함수로 이메일 trim/lower,
  비밀번호 최소8 Unicode 코드포인트·영문 대/소문자·숫자·ASCII 특수기호 중3종류 이상·UTF-8 72바이트 이하·확인값 일치·BCrypt cost12 저장. 확인값은 미저장.
  알 수 없는 필드400, DB UNIQUE 최종 판정에 의한 중복409. 비밀번호 공백은 보존한다.
- `/api/v1/auth/login`: 이메일/비밀번호 검증·200, 세션 ID 변경·SecurityContext 명시 저장·CSRF 폐기/재조회.
  없는 이메일에도 같은 비용의 더미 해시를 검증하고 동일401을 반환한다.
- `/api/v1/auth/me`: 회원 DTO만 반환. BIGINT ID는 문자열, 시각은 UTC ISO8601, hash/version/세션 미포함.
- `/api/v1/auth/logout`: 인증·CSRF 통과 후 세션/쿠키 폐기·204. 비로그인+정상CSRF401, 토큰 누락403.
- `/signup`, `/login`, `/account`: 폼 검증·버튼 잠금·오류/로딩/재시도·입력 라벨/초점 표시·모바일 레이아웃.
  로그인/로그아웃 후 진행 중 조회를 취소하고 개인 캐시를 비운다. 암호·회원·세션을 localStorage에 저장하지 않는다.

세션은 JSESSIONID·HttpOnly·SameSite=Lax·idle30분이다. 개발 HTTP는 Secure=false이며 HTTPS 운영 시
`SESSION_COOKIE_SECURE=true`로 실행한다. 유효한 세션 요청마다 현재 회원의 role/security_version을 DB에서 확인한다.
불일치는 CSRF 판정보다 먼저 세션을 폐기하고401을 반환한다. DB 장애는503, 이미 처리 중인 요청은 소급 취소하지 않는다.

## 로그인 실패 제한

정규화된 이메일+실제 연결의 remoteAddr별 첫 실패로부터 고정5분 동안5회 실패를 허용하고 다음 요청은429·Retry-After를 반환한다.
성공 시 해당 키의 실패 기록을 비운다. 계정별 잠금은 같은 계정의 경쟁만 직렬화하며 다른 계정의 BCrypt를 막지 않는다.
기본 최대10,000키, 만료된 미사용 키를 회수한다. 용량이 가득 차면 새 키도429로 거절하며 유효한 실패 기록을 임의 축출하지 않는다.
`studyroom.auth.limiter-capacity`로 용량을 조정할 수 있다. 전체 방어·분산 처리 기능을 의미하지 않는다.
메모리 기록은 프로세스 재시작 시 사라지고 여러 인스턴스 사이에 공유되지 않는다.

`server.forward-headers-strategy=none`이므로 임의 X-Forwarded-For를 신뢰하지 않는다.
현재 Jupyter/Vite/Nginx 뒤에서는 remoteAddr가 프록시 주소로 묶여 계정별 제한이 더 넓게 공유될 수 있다.
A12에서 직접 접근 차단과 신뢰 프록시 목록을 함께 확정한 뒤 실제 사용자 IP 전달을 적용해야 한다.

## 명시적 관리 명령

웹에서는 운영자 생성·권한 변경 API를 제공하지 않는다. DB 자격 증명을 가진 허용된 OS 작업자가 명령을 실행한다.
권한 변경에는 기존 ADMIN의 이메일/비밀번호 인증도 필요하다. 입력한 actorId를 인증으로 사용하지 않는다.
실제 계정·암호는 Git/명령 인수/셸 기록에 넣지 않는다. 암호 환경변수는 비밀 저장소가 실행 프로세스에 주입하거나
직접 실행 JAR의 콘솔 보안 입력으로 받는다. 임시 가상 계정 외 실제 운영 계정 생성은 수행하지 않았다.

Java21과 DB 환경변수를 준비한 뒤 프로젝트 루트에서 실행한다.

```sh
./backend/gradlew -p backend bootJar --no-daemon --console plain
java -Dloader.main=com.studyroom.auth.AccountAdminCommand \
  -cp backend/build/libs/studyroom-backend-0.1.0.jar \
  org.springframework.boot.loader.launch.PropertiesLauncher bootstrap-admin
```

최초 생성 입력: `STUDYROOM_ADMIN_EMAIL`, `STUDYROOM_ADMIN_NAME`, `STUDYROOM_ADMIN_PASSWORD`.
암호 환경변수를 생략하면 실제 콘솔에서 숨김 입력을 요청한다. ADMIN이 이미 있거나 이메일이 기존 회원과 같으면 실패한다.
일반 웹 시작에서는 계정을 만들지 않는다. 같은 관리 잠금에서 검사해 동시에 최초 명령을 실행해도 두 번 생성하지 않는다.

권한 부여/회수는 위 JAR 명령의 마지막 인수를 `set-role`로 바꾸고 다음 입력을 제공한다.

- `STUDYROOM_OPERATOR_EMAIL`, `STUDYROOM_OPERATOR_PASSWORD`: 현재 ADMIN 인증. 암호 생략 시 보안 입력.
- `STUDYROOM_TARGET_EMAIL`: 대상 회원.
- `STUDYROOM_TARGET_ROLE`: USER 또는 ADMIN.

편의를 위한 Gradle 작업 `./backend/gradlew -p backend accountAdmin --args=set-role`도 제공한다.
Gradle 실행은 보안 콘솔을 제공하지 않을 수 있으므로 암호 환경 주입이 필요하다. 비밀번호를 `--args`로 넘기지 않는다.
환경변수도 같은 OS 사용자/관리자에게 보일 수 있으므로 공용 계정으로 실행하지 않고 작업 후 해제한다.
명령 종료코드0은 성공,1은 입력/권한/DB/마지막 운영자 조건 실패,2는 잘못된 명령이다. 실패 원문/비밀값은 출력하지 않는다.

최초 생성과 역할 변경은 공통 `pg_advisory_xact_lock(7310003)` 아래에서 최신 데이터를 확인한다.
역할 변경은 대상 행도 잠그고 마지막 ADMIN 회수를 거절한다. 실제 변경만 version/updatedAt을 갱신하며,
actor/전후 역할/version 허용 목록의 감사 이력을 같은 트랜잭션에 저장한다. 감사 기록 실패 시 전체 롤백한다.
웹 프로세스와 다른 JVM에서 변경해도 다음 인증 요청이 DB 버전을 확인하므로 기존 세션은401이 된다.

## 로그와 테스트

JDBC `logServerErrorDetail=false`로 중복 오류의 행 값이 ORM 로그에 들어가지 않게 한다.
Compose의 PostgreSQL은 `log_error_verbosity=terse`, `log_min_error_statement=panic`,
`log_parameter_max_length_on_error=0`으로 상세 행/SQL/파라미터 로그를 제한한다. SQLSTATE 등 오류 유형은 유지된다.
별도 DB를 운영하면 동일한 로그 정책을 적용해야 한다. SQL/바인드 DEBUG·TRACE를 운영에서 켜지 않는다.
기존 실행 DB에는 자동 적용되지 않으며 다음 계획된 Compose 기동 때 반영된다.

```sh
./backend/gradlew -p backend clean test bootJar --no-daemon --console plain
python3 backend/scripts/verify_compose.py
cd frontend
npm ci
npm test
npm run typecheck
npm run lint
npm run build
npx --no-install playwright install --with-deps chromium --only-shell
cd ..
python3 backend/scripts/verify_auth_e2e.py
```

브라우저 실행기는 임시 Docker DB·임시 포트의 실제 JAR/Vite를 준비하고 종료 시 자신이 만든 자원만 정리한다.
운영/개발 DB 환경과 JVM 설정을 상속하지 않고 테스트 DB로 덮어쓴다. Jupyter 기본 경로를 재현하지만 실제 학교 SSO를
통과하는 검증은 아니다. Docker·Java21·Node24·Chromium 런타임/폰트가 필요하며 호스트 패키지 변경은 사전 운영 절차를 따른다.
현재 제한된 Jupyter에서 사용한 사용자 캐시 라이브러리/폰트 준비 과정은 검증 기록에 구분한다.

`integration-test` CI는 실제 DB·브라우저와 별도 관리자 JVM까지 검사하며 경로 필터로 건너뛰지 않는다.
현재 검사는 A03 인증까지이며 예약/룸/제한 전체 E2E를 대신하지 않는다. [실행 결과](test-results/a03-auth.md)를 확인한다.

## 구현 근거

- [Spring Security 세션 저장](https://docs.spring.io/spring-security/reference/servlet/authentication/session-management.html): 직접 로그인 처리 시 저장소 명시 사용.
- [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html): 익명 변경 요청 보호와 로그인/로그아웃 뒤 토큰 갱신.
- [pgJDBC 오류 상세 설정](https://jdbc.postgresql.org/documentation/publicapi/org/postgresql/PGProperty.html): LOG_SERVER_ERROR_DETAIL.

## 2026-12-27 신규 비밀번호 정책(D16)

가입과 최초 운영자 생성은8코드포인트/4종류 중3종류/UTF-8 72바이트 이하를 요구한다. ASCII영문 대문자·소문자·숫자·공백 제외 기호32개로 종류를 세고, 비ASCII나 공백은 종류 수에 포함하지 않지만 원문은 보존한다.8자리 `Abcdef12`처럼 특수문자가 없어도 나머지3종류면 허용하며 네 종류를 모두 강제하지 않는다.

기존 로그인과 set-role 작업자 인증은 종전1문자 이상/72바이트 이하만 검사한다. 기존 저장 hash·회원·세션을 자동 변경하거나 비밀번호 재설정을 요구하지 않는다. 새 가입 거절은400 VALIDATION_ERROR이며 비밀번호/확인값은 응답·로그·저장 결과에 노출하지 않는다.

실제 신규8자 가입/로그인,12자 단순암호 거절·추가계정/감사 없음, 기존 단순암호의 사용자 로그인/운영자 권한 변경 인증,72/73바이트·공백 보존을 실제PG HTTP/관리 서비스에서 검사한다. PC·모바일 브라우저도 실제8자 가입/로그인과 클라이언트 차단을 확인한다. 최신 구현·명세·실행 결과는 [검증 기록](test-results/password-policy.md)을 따른다. 이전 절의 A03 구현 당시 테스트 범위는 역사 기록이며 이번 전체 서비스 수용 완료로 해석하지 않는다.
