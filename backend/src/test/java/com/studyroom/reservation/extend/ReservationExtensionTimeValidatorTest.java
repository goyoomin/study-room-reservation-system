package com.studyroom.reservation.extend;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ReservationExtensionTimeValidatorTest {
    private final ReservationExtensionTimeValidator validator = new ReservationExtensionTimeValidator();
    private final ReservationExtensionTimeValidator.Rules rules = new ReservationExtensionTimeValidator.Rules(
            ZoneId.of("Asia/Seoul"), LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 60, 240, 30);

    // 누적/총길이 또는 날짜/영업/슬롯 검사를 생략하면 이 literal 입력의 결과가 달라진다.
    @ParameterizedTest
    @MethodSource("validExtensions")
    void acceptsOnlyTheAdditionalTimeWithinTheOriginalAllowance(
            String start, String originalEnd, String currentEnd, String requestedEnd, String now) {
        assertThatCode(() -> validate(start, originalEnd, currentEnd, requestedEnd, now))
                .doesNotThrowAnyException();
    }

    static Stream<Arguments> validExtensions() {
        return Stream.of(
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T12:00+09:00", "2027-01-05T12:00+09:00", "2027-01-05T13:00+09:00", "2027-01-05T11:30+09:00"),
                Arguments.of("2027-01-05T10:00+09:00", "2027-01-05T10:30+09:00", "2027-01-05T10:30+09:00", "2027-01-05T11:00+09:00", "2027-01-05T09:00+09:00"),
                Arguments.of("2027-01-05T10:00+09:00", "2027-01-05T10:30+09:00", "2027-01-05T10:30+09:00", "2027-01-05T11:30+09:00", "2027-01-05T10:00+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T12:00+09:00", "2027-01-05T12:30+09:00", "2027-01-05T13:00+09:00", "2027-01-05T12:00+09:00"),
                Arguments.of("2027-01-05T18:00+09:00", "2027-01-05T21:00+09:00", "2027-01-05T21:00+09:00", "2027-01-05T22:00+09:00", "2027-01-05T20:30+09:00"),
                // 오프셋 표현이 달라도 서울의 같은 날/경계/경과시간으로 판단한다.
                Arguments.of("2027-01-05T00:00Z", "2027-01-05T03:00Z", "2027-01-05T03:00Z", "2027-01-04T23:00-05:00", "2027-01-05T02:30Z"),
                // 이미 생성된 예약에 생성시의 미래시작/14개날짜 조건을 다시 적용하지 않는다.
                Arguments.of("2027-02-05T09:00+09:00", "2027-02-05T10:00+09:00", "2027-02-05T10:00+09:00", "2027-02-05T11:00+09:00", "2027-01-05T09:00+09:00"),
                Arguments.of("2027-12-31T19:00+09:00", "2027-12-31T21:00+09:00", "2027-12-31T21:00+09:00", "2027-12-31T22:00+09:00", "2027-12-31T20:30+09:00"),
                Arguments.of("2028-02-29T19:00+09:00", "2028-02-29T21:00+09:00", "2028-02-29T21:00+09:00", "2028-02-29T22:00+09:00", "2028-02-29T20:30+09:00"));
    }

    @ParameterizedTest
    @MethodSource("invalidExtensions")
    void rejectsInvalidAdditionalIntervals(String start, String originalEnd, String currentEnd, String requestedEnd) {
        assertThatThrownBy(() -> validate(start, originalEnd, currentEnd, requestedEnd, "2027-01-05T08:00+09:00"))
                .isInstanceOf(InvalidReservationExtension.class);
    }

    static Stream<Arguments> invalidExtensions() {
        return Stream.of(
                // 0/역전/15분/90분 연장, 초·나노초를 조용히 반올림하지 않는다.
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T09:30+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:15+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T11:30+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:30:01+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:30:00.000000001+09:00"),
                // 현재 종료를 기준으로 추가60분을 매번 초기화하면 누적90분을 잘못 수용한다.
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:30+09:00", "2027-01-05T11:30+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T11:00+09:00", "2027-01-05T11:30+09:00"),
                // 누적 연장은60분 이내여도 전체 길이가4시간을 넘으면 거절한다.
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T13:00+09:00", "2027-01-05T13:00+09:00", "2027-01-05T13:30+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T12:30+09:00", "2027-01-05T13:00+09:00", "2027-01-05T13:30+09:00"),
                // 원본 시작/종료/현재 종료의 무효 순서와 슬롯을 검증한다.
                Arguments.of("2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:30+09:00"),
                Arguments.of("2027-01-05T11:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:30+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T11:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T11:30+09:00"),
                Arguments.of("2027-01-05T09:15+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:30+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:15+09:00", "2027-01-05T10:30+09:00", "2027-01-05T11:00+09:00"),
                Arguments.of("2027-01-05T09:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:15+09:00", "2027-01-05T11:00+09:00"),
                Arguments.of("2027-01-05T09:00:01+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:30+09:00"),
                // 영업시간/서울 날짜를 넘는 연장은 길이가 짧아도 허용하지 않는다.
                Arguments.of("2027-01-05T08:30+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:00+09:00", "2027-01-05T10:30+09:00"),
                Arguments.of("2027-01-05T19:00+09:00", "2027-01-05T22:00+09:00", "2027-01-05T22:00+09:00", "2027-01-05T22:30+09:00"),
                Arguments.of("2027-01-05T21:00+09:00", "2027-01-05T23:00+09:00", "2027-01-05T23:00+09:00", "2027-01-06T00:00+09:00"),
                Arguments.of("2027-01-04T21:00+09:00", "2027-01-05T00:00+09:00", "2027-01-05T00:00+09:00", "2027-01-05T00:30+09:00"));
    }

    @Test
    void measuresTheDeadlineAgainstTheCurrentEndWithoutMinuteTruncation() {
        Instant start = t("2027-01-05T09:00+09:00"), original = t("2027-01-05T12:00+09:00");
        Instant current = t("2027-01-05T12:30+09:00"), requested = t("2027-01-05T13:00+09:00");
        Instant deadline = t("2027-01-05T12:00+09:00");
        assertThatCode(() -> validator.validate(start, original, current, requested, deadline, rules)).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate(start, original, current, requested, deadline.minusNanos(1), rules)).doesNotThrowAnyException();
        for (Instant late : new Instant[]{deadline.plusNanos(1), current, current.plusNanos(1)}) {
            assertThatThrownBy(() -> validator.validate(start, original, current, requested, late, rules))
                    .isInstanceOf(InvalidReservationExtension.class);
        }
    }

    @Test
    void usesEverySuppliedRuleInsteadOfHardCodedDefaults() {
        var changed = new ReservationExtensionTimeValidator.Rules(
                ZoneId.of("Asia/Seoul"), LocalTime.of(10, 0), LocalTime.of(13, 0), 15, 30, 120, 15);
        Instant start=t("2027-01-05T10:00+09:00"), original=t("2027-01-05T11:30+09:00");
        Instant now=t("2027-01-05T11:15+09:00");
        assertThatCode(() -> validator.validate(start, original, original, t("2027-01-05T11:45+09:00"), now, changed)).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate(start, original, original, t("2027-01-05T12:00+09:00"), now, changed)).doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.validate(start, original, original, t("2027-01-05T12:00+09:00"), now.plusNanos(1), changed)).isInstanceOf(InvalidReservationExtension.class);
        assertThatThrownBy(() -> validator.validate(start, original, original, t("2027-01-05T12:15+09:00"), now, changed)).isInstanceOf(InvalidReservationExtension.class);
        assertThatThrownBy(() -> validator.validate(t("2027-01-05T09:45+09:00"), original, original, t("2027-01-05T11:45+09:00"), now, changed)).isInstanceOf(InvalidReservationExtension.class);
        assertThatThrownBy(() -> validator.validate(t("2027-01-05T11:00+09:00"), t("2027-01-05T13:00+09:00"), t("2027-01-05T13:00+09:00"), t("2027-01-05T13:15+09:00"), now, changed)).isInstanceOf(InvalidReservationExtension.class);
    }

    @Test
    void returnsSafeDomainFailureForMissingOrUnrepresentableReservationTimes() {
        Instant a=t("2027-01-05T09:00+09:00"), b=t("2027-01-05T10:00+09:00");
        Instant c=t("2027-01-05T10:30+09:00"), now=t("2027-01-05T08:00+09:00");
        for (Instant[] row : new Instant[][]{{null,b,b,c},{a,null,b,c},{a,b,null,c},{a,b,b,null},
                {Instant.MIN,b,b,c},{a,Instant.MAX,Instant.MAX,Instant.MAX},{a,b,b,Instant.MAX}}) {
            assertThatThrownBy(() -> validator.validate(row[0],row[1],row[2],row[3],now,rules))
                    .isInstanceOf(InvalidReservationExtension.class)
                    .hasMessage("예약 연장 시간이 이용 규칙을 충족하지 않습니다.");
        }
    }

    @ParameterizedTest
    @MethodSource("invalidPolicies")
    void rejectsInvalidPolicyConfiguration(LocalTime open, LocalTime close, int slot, int extension, int total, int notice) {
        assertThatThrownBy(() -> new ReservationExtensionTimeValidator.Rules(ZoneId.of("Asia/Seoul"), open, close, slot, extension, total, notice))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> invalidPolicies() {
        return Stream.of(
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), 0,60,240,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), -1,60,240,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), 30,0,240,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), 30,60,0,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), 30,60,240,0),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), 30,60,240,-1),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), 30,45,240,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), 30,60,225,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0), 30,90,60,30),
                Arguments.of(LocalTime.of(22,0), LocalTime.of(9,0), 30,60,240,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(9,0), 30,60,240,30),
                Arguments.of(LocalTime.of(9,0,1), LocalTime.of(22,0), 30,60,240,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(22,0,0,1), 30,60,240,30),
                Arguments.of(LocalTime.of(9,15), LocalTime.of(22,0), 30,60,240,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(21,45), 30,60,240,30),
                Arguments.of(LocalTime.of(9,0), LocalTime.of(10,0), 30,60,240,30));
    }

    @Test
    void requiresTheFacilityZoneAndServerInputs() {
        assertThatThrownBy(() -> new ReservationExtensionTimeValidator.Rules(ZoneOffset.UTC, LocalTime.of(9,0), LocalTime.of(22,0),30,60,240,30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReservationExtensionTimeValidator.Rules(null, LocalTime.of(9,0), LocalTime.of(22,0),30,60,240,30)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ReservationExtensionTimeValidator.Rules(ZoneId.of("Asia/Seoul"), null, LocalTime.of(22,0),30,60,240,30)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ReservationExtensionTimeValidator.Rules(ZoneId.of("Asia/Seoul"), LocalTime.of(9,0), null,30,60,240,30)).isInstanceOf(NullPointerException.class);
        Instant start=t("2027-01-05T09:00+09:00"), end=t("2027-01-05T10:00+09:00"), requested=t("2027-01-05T10:30+09:00");
        assertThatThrownBy(() -> validator.validate(start,end,end,requested,null,rules)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> validator.validate(start,end,end,requested,t("2027-01-05T08:00+09:00"),null)).isInstanceOf(NullPointerException.class);
    }

    private void validate(String start, String originalEnd, String currentEnd, String requestedEnd, String now) {
        validator.validate(t(start), t(originalEnd), t(currentEnd), t(requestedEnd), t(now), rules);
    }
    private static Instant t(String value) { return OffsetDateTime.parse(value).toInstant(); }
}
