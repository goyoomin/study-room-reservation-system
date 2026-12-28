# 예약 연장 시간 코어 검증 (2026-12-28 UTC)

작성/실행 송원진. 기준 `63bb3c8b604953568465db990f4419a074d8ab04`(PR37, devbdbc 포함), 개인 `wonjin/feature-a07-extension-policy`. 최종 제출 SHA의 CI 결과는 PR Checks·연결 이슈에 기록한다. 문서의 사전 검증 결과를 이후 SHA 성공으로 소급하지 않는다.

범위는 [순수 시간 판정](../reservation-extension.md)이다. 연장 API/UI/DB 변경·원본종료 영속보존·실제 신규 경합은 구현/실행하지 않았다. 기존 서비스/계정/13checkout은 보존했다.

## 환경과 기준

Linux aarch64, Temurin21.0.13.1, Gradle Wrapper9.9.3, Python3.13.15. 로컬 JVM은 CPU2/worker1/heap256MiB/Metaspace192MiB/SerialGC의 외부 init script로 제한했고 추적 build/CI 설정은 변경하지 않았다.

2026-12-28T15:42:45Z의 기존 생성40/취소4/가용성22=66개는 PASS/실패·오류·skip0. Python55, 문서·계약·PR경로20, OpenAPI20operations/24schemas/16요청계약도 기준 PASS다.

## RED → GREEN

- 먼저 새 테스트를 작성한 뒤 타입 부재로 compileTestJava 실패를 확인했다. 이 실행은 테스트 실행이 아니며 이전 기준 XML66건을 성공으로 세지 않았다.
- 실행 가능한 빈 인터페이스에서2026-12-28T15:45:13Z 새50개 중41FAIL/0ERROR/0skip(유효입력9PASS)을 확인했다. 마감·누적/총길이·무효시각/설정 검사의 부재 때문이다.
- 최소 순수 판정 구현 후15:45:58Z 새50개 PASS/실패·오류·skip0. 기존 생성/취소/가용성 및 인증/진단을 합친 최종 선택 회귀와 문서/Python 재검증은 실제 종료 결과를 별도로 기록한다.

재현 명령(backend cwd):

```sh
./gradlew test --tests com.studyroom.reservation.extend.ReservationExtensionTimeValidatorTest --no-daemon --console plain --max-workers=1
./gradlew test --tests com.studyroom.reservation.extend.ReservationExtensionTimeValidatorTest --tests com.studyroom.reservation.create.ReservationTimeValidatorTest --tests com.studyroom.reservation.cancel.CancellationPolicyTest --tests com.studyroom.availability.AvailabilityCalculatorTest --tests com.studyroom.auth.AuthPasswordPolicyTest --tests com.studyroom.auth.SessionVersionFilterTest --tests com.studyroom.auth.LoginAttemptLimiterTest --tests com.studyroom.support.OutageEvidenceTest --no-daemon --console plain --max-workers=1
```

실행 시 위 자원 제한을 외부 init script/JVM 인수로 추가했다. scripts/validate_docs.py, scripts/tests discovery, backend/scripts/tests discovery 및 git diff --check를 사용한다. XML·시각·명령/종료코드·원시 로그는 로컬 작업 근거에 보존한다.

## 미실행과 한계

이번 로컬 PG/전체Java/JAR·실제 브라우저·이미지는 최근 native-thread/Docker 장애와 기존 실행 화면 보존으로 NOT RUN이다. 최종 같은SHA CI5에서 기존 전체PG/API20/컨테이너8/DB503/복원/Playwright29+모의22 회귀의 실제 실행·원시 로그를 확인한다. 이 기존 기능 회귀는 새 연장 API의 검증이 아니다.

현재 미리보기는 기존 버전이다. PR34 동일ADMIN 재확인시 운영제한 초안/필터소실 P2, 원본종료 저장/실제API·내예약UI/실제경합·알림, 사람승인·병합·배포·전체운영수용은 별도다. 실행하지 않은 검사를 PASS로 기록하지 않는다.

## 최종 로컬 선택 회귀

2026-12-28T15:46:36.081072+00:00 실행, 2026-12-28T15:46:40.456393+00:00 종료: 새50+기존 생성40/취소4/가용성22+인증/진단45=총161개 PASS, 실패/오류/skip0. XML161개 testcase와 Gradle :test 실제 실행을 확인했다. 이 결과는 로컬 전체PG suite 성공을 의미하지 않는다.

최종 문서/계약/PR경로20개 PASS, OpenAPI20operations/24schemas/16요청사례/링크162개 PASS(15:48:04~15:48:21Z). 기준 Python55개도 같은 변경되지 않은 검사 코드로 PASS. 기본 Gradle의 기존 deprecation 안내와 계측 JVM CDS 경고는 관찰했으며 실패로 숨기거나 새 실행 오류로 분류하지 않았다.
