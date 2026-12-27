# D16 비밀번호 정책 검증 기록

송원진 / 2026-12-27 UTC / 개인 wonjin/feature-a03-password-policy / 기준ad2eec830680a765f1be7a1a9590458cf884a661(devbdbc포함).

사용자의신규비밀번호8코드포인트·ASCII4종류중3종류와기존UTF8 72바이트상한을 반영한다. 원문공백보존/기존로그인1문자/권한변경인증/BCrypt cost12·기존hash/세션은유지한다. [D16](../decisions.md)·[기능안내](../a03-auth.md)·[테스트계획](../test-plan.md)을 따른다.

## 기준과 RED→GREEN

- fresh npm ci후 Node4/Vitest145·Python55·OpenAPI20operation/23schema/16case 기준PASS.
- 제품변경 전 실제 AuthInputs 순수Java28개 중22FAIL/0ERROR/skip0.8자거절·긴약한암호허용을 확인했다. 기존로그인control은성공했다.
- Zod schema26개 중20FAIL/6PASS. 실제OpenAPI요청회귀7메서드에서51개subtest/assertion 실패를 확인했다(51개독립메서드로세지않음).
- 최소구현후 Java28 PASS/0failerrskip,Auth schema/기존화면35 PASS,문서·경로·신규계약20 PASS. Java는DB없는검사만CPU2·worker1·SerialGC/heap256MiB·metaspace192MiB로실행했다. 초기RED2026-12-27T15:48:21Z/초기GREEN15:49:52Z,환경Linuxaarch64/Temurin21/Python3.13.15/Node24.22.2/npm11.19.1.

## 새 실제 회귀와 최종 확인

실제PG검사에8자신규가입/로그인·12자약한암호거절/저장0,기존단순암호hash사용자로그인/운영자권한변경,bootstrap8자/약한암호거절/감사0,72/73바이트·공백보존을 추가했다. 실제PC/mobilePlaywright에클라이언트약한암호차단/POST0→8자가입201→로그인/가로넘침0을 추가했다. 로컬전체순수/FE/타입/린트/빌드/계약/정적검사와 최종SHA원격결과는완료후아래기록 또는PR/이슈36에연결한다.

로컬 실제PG/fullJava/서버JAR브라우저/Docker이미지는 최근native-thread·Docker장애와preview보호로NOT RUN이다. Playwright목록/컴파일·순수단위성공을실제서버검증으로세지않는다. 기존룸/예약/운영/DB복원/민감값보호와최신UI를같은SHA CI에서함께확인한다. 운영자생성DB/JAR·비밀번호hash/계정변경은CI의자기격리자원에한하며기존개발/운영계정수정/배포가아니다.

기존PR34초안손실P2·사람승인/Ready/실제dev병합/전체운영수용은별도로남는다. 최신제출SHA·명령/시각/실제결과/실패/미실행을기록하고확인하지않은검사를성공으로선기록하지않는다.

## 제출 전 로컬 최종 결과

2026-12-27T15:56:24.751387+00:00 변경 작업트리에서다음명령을실행했다. 제출SHA와동일HEAD CI의실제결과는이슈36/PR Checks에연결한다.

- Gradle test 선택순수4클래스(AuthPasswordPolicy28/SessionVersionFilter6/LoginAttemptLimiter4/OutageEvidence7) **45PASS/실패·오류·skip0**. `--tests`4개·`--no-daemon --max-workers=1`, 로컬전용init의CPU2/SerialGC/heap256MiB/metaspace192MiB. 새실제PG테스트는컴파일됐지만선택실행하지않았다.
- `npm test -- --maxWorkers=1`:Node4/Vitest170 PASS. `npm run typecheck`, `npm run lint`, `npm run build` PASS. npmci는잠금파일을변경하지않았다.
- `python3 -m unittest discover -s backend/scripts/tests -v`:55PASS. `python3 -m unittest discover -s scripts/tests -v`:20PASS. `python3 scripts/validate_docs.py`:20operation/24schema/16요청계약PASS.
- `python3 -m compileall -q backend/scripts scripts`, `git diff --check` PASS.
- `E2E_BASE_URL=http://127.0.0.1:1/ npm exec -- playwright test --list`:29개/10파일목록확인(PC/mobile신규각1). 이명령은서버/브라우저를실행하지않았으며실제29PASS로세지않는다.

서버/폼/OpenAPI는4가지3종류조합·ASCII기호32개·공백/비ASCII제외·코드포인트경계와기존로그인정책을각검증기로확인했다. 새요청공통SignupPassword참조외API응답/오류코드·권한/세션/해싱cost·예약정책·DB/Flyway·버전/lock·Actions는유지한다. 기존PR34초안/필터손실P2도그대로남는다.
