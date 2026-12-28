# A07 예약 연장 API 검증 (2026-12-28 UTC)

실행/작성 송원진. 기준9ea888056da04e82ef1c6793576246a118829c10(devbdbc포함), 개인wonjin/feature-a07-reservation-extension, [PR41](https://github.com/goyoomin/study-room-reservation-system/pull/41)·[이슈40](https://github.com/goyoomin/study-room-reservation-system/issues/40). 최종 제출 SHA와 실제 결과는 Checks/이슈에 남기며 사전 결과를 후속 SHA 성공으로 소급하지 않는다.

## 기준과 RED

Linuxaarch64/Temurin21.0.13.1/Gradle9.9.3/Python3.13.15. 로컬 순수 JVM은 외부 init script의 CPU2/worker1/heap256MiB/Metaspace192MiB/SerialGC로 제한했다. 기본 빌드/CI 설정은 바꾸지 않았다.

- 기존순수161개 PASS/실패오류skip0, Python55 PASS. 새 실제PG/HTTP 테스트는 compileTestJava만로컬확인했고 실행성공으로세지않았다.
- 테스트만commit한723f20f의backend52334620400 실제전체473개중새27FAIL,실패헤더는모두새API/마이그레이션테스트다. 기존추가실패0. 미구현endpoint/응답원본필드·V005부재와공통잠금대기미발생의기대실패를확인했다. 원시실패로그를보존했다.
- 실제JSONSchema요청/원본응답2FAIL→2PASS, 새Problem코드2개subtestFAIL→3메서드PASS. operation정상2xxcoverage는21개로확대할때미등록1FAIL→3PASS. 기존D15정책숫자는바꾸지않았다.
- 입력RFC3339회귀24개중분만있는시각/초있는오프셋/확장연도3FAIL(오류0)→strict형식보완후24PASS. 첫외부검증helper호출이름오류(FileNotFoundError:--tests)는제품검사미실행으로분리하고올바른명령의실제RED/GREEN으로기록했다.

## 로컬 재현 명령

```sh
cd backend
./gradlew test --tests com.studyroom.reservation.extend.ReservationExtensionInputTest --tests com.studyroom.reservation.extend.ReservationExtensionTimeValidatorTest --no-daemon --console plain --max-workers=1
./gradlew compileTestJava --no-daemon --console plain --max-workers=1
```

실행에는 위외부자원제한을추가했다. 전체선택회귀/문서23·서버Python55/API21op25schema·타입없는컴파일과실제테스트·원격동일SHA CI5/새27개API·migration/기존전체서버·컨테이너8/API21/복원/실제29+모의22의실제종료결과는후속기록으로구분한다.

## 미실행과 수용 한계

로컬PG/전체Java/JAR·실제브라우저·이미지는최근native-thread/Docker장애와기존미리보기보존으로NOT RUN. 실제운영DB/기존미리보기교체·배포/학교SSO/물리기기·대규모migration/완전무중단·사람승인·전체운영수용은미수행이다. V005는DDL잠금과CHECK검증비용이존재하며운영에직접적용하지않는다. 기존원본migration보존과새빈/업그레이드DB만CI에서검증한다.

UI/서버정책응답·캐시/알림연결은다음작업이다. 기존PR34같은ADMIN재확인때운영제한초안/필터소실P2는여전히별도미해결Important다. API회귀21개와복원target일부검증/기존화면29개를새연장UI성공으로세지않는다. 현재실행화면은이전버전이다.

기존 엄격 Zod 응답 파서가 새 originalEndAt을 거절하는 호환 문제를 확인했다. 예약 생성/내예약 API 파서2곳과 회귀만 최소 수정한다. 새필드는존재하면timestamp로검증하고미제공은이전서버호환으로허용하며다른추가필드/개인정보거절은유지한다. 화면/라우터/디자인/의존성·lock은변경하지않고고유민의내예약UI담당을유지한다. 실제2개새유효응답회귀실패확인후보완한다.

## 최종 로컬 선택 검증

2026-12-28T16:27:32.880895+00:00~2026-12-28T16:27:37.489707+00:00: 새입력24+기존161=순수185개 PASS/실패오류skip0. 컴파일과실제선택테스트를구분했다. freshnpmci/기준Node4·Vitest170 후엄격응답호환의새2개실패를관찰했고, 최소파서보완후Node4/Vitest174·typecheck/ESLint/build PASS. 문서23·Python55·OpenAPI21operations/25schemas/16요청사례·링크168 PASS. 기존D15검사의구operation20기대만21로조정했으며예약180분/14일·제한null정책은보존했다.

백업전실제연장/원본보존을추가해target복원후반복200/시각감사불변·누적초과400·가용21을확인하도록했다. 기존복원5표식과최종ACTIVE2/CANCELLED1·원자롤백/자기정리는유지한다. 이실제PG/HTTP/컨테이너/복원의새같은SHA GREEN은아직실행완료전이며최종Checks/이슈40에실제결과를별도기록한다.

## 독립 검토와 취소 이력 보강

독립 검토eb287e6에서신규Critical0/Important0/Minor1을받았다. Minor는V004→V005테스트가취소이력보존을표방하지만ACTIVE단일행만seed한공백이다. V004에서고정취소시각/주체/updated_at의CANCELLED행을추가하고정렬전체행JSON과모든원본NULL을전후비교하도록보강했다. 제품migration은바꾸지않았다. 보강의컴파일/최종같은SHA실제PG결과를별도로확인하며새SHA가독립재검토됐다고기록하지않는다.

## 구현 후보의 원격 실패와 컨테이너 검증 보완

eb287e6의backend52337922413은실제PG/전체Java/JAR·DB중단진단·Compose/context까지통과했으나verify_backend_container.py:128의기존migration개수4단언에서실패해API/복원후속단계는skipped였다. V005를포함한5개와version005성공1개를명시적으로검사하도록기대값을보완했다. 기준완화/수동rerun/환경오류추정/제품테스트실패은폐가아니며같은최종새SHA전체CI로재검증한다. 이이전실패로그/실행메타데이터는별도보존한다.

## 상태별 오류 응답 명세 보완

9f30afe backend52339307868은전체PG/Java/JAR·V005컨테이너8까지통과하고기존20개API회귀및새연장정상/반복/누적200을실행했다. 누적초과400의실제응답을계약검사할때새오류를공통Problem에는등록했지만상태별400/409의code enum에서누락한문제를확인해API검사FAIL/복원skipped로기록했다. 실제ApiContract.check를사용한3개회귀에서새400/409수용2subFAIL을확인후정확히새2코드만해당상태에추가했다. 잘못된상태·다른operation오류거절과기존오류허용은유지한다. 서버Python은55+새3=58개로확대한다. 이전실패원시로그/jobs를보존하고최종같은SHA전체검증을수행한다.
