package com.studyroom.reservation.create;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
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

class ReservationTimeValidatorTest {
    private final ReservationTimeValidator validator = new ReservationTimeValidator();
    private final Instant now = Clock.fixed(Instant.parse("2027-01-04T23:00:00Z"), ZoneOffset.UTC).instant();
    private final ReservationTimeValidator.Rules rules = new ReservationTimeValidator.Rules(
            ZoneId.of("Asia/Seoul"), LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 30, 180, 14);

    @ParameterizedTest
    @MethodSource("validTimes")
    void acceptsBusinessAndDurationAndBookingWindowBoundaries(String start, String end) {
        assertThatCode(() -> validator.validate(instant(start), instant(end), now, rules)).doesNotThrowAnyException();
    }

    static Stream<Arguments> validTimes() {
        return Stream.of(
                Arguments.of("2027-01-05T09:00:00+09:00", "2027-01-05T09:30:00+09:00"),
                Arguments.of("2027-01-05T19:00:00+09:00", "2027-01-05T22:00:00+09:00"),
                Arguments.of("2027-01-18T09:00:00+09:00", "2027-01-18T09:30:00+09:00"),
                Arguments.of("2027-01-05T01:00:00Z", "2027-01-04T20:30:00-05:00"));
    }

    @ParameterizedTest
    @MethodSource("invalidTimes")
    void rejectsInvalidReservationTimes(String start, String end) {
        assertInvalid(instant(start), instant(end), now, rules);
    }

    static Stream<Arguments> invalidTimes() {
        return Stream.of(
                // 같은 시각·역전·최소 미만·최대 초과
                Arguments.of("2027-01-05T10:00:00+09:00", "2027-01-05T10:00:00+09:00"),
                Arguments.of("2027-01-05T11:00:00+09:00", "2027-01-05T10:00:00+09:00"),
                Arguments.of("2027-01-05T10:00:00+09:00", "2027-01-05T10:15:00+09:00"),
                Arguments.of("2027-01-05T10:00:00+09:00", "2027-01-05T13:30:00+09:00"),
                // 길이가 30분이어도 시작·종료가 슬롯 경계를 벗어나면 거절
                Arguments.of("2027-01-05T10:15:00+09:00", "2027-01-05T10:45:00+09:00"),
                Arguments.of("2027-01-05T10:00:01+09:00", "2027-01-05T10:30:01+09:00"),
                Arguments.of("2027-01-05T10:00:00+09:00", "2027-01-05T10:30:01+09:00"),
                Arguments.of("2027-01-05T10:00:00.000000001+09:00", "2027-01-05T10:30:00.000000001+09:00"),
                Arguments.of("2027-01-05T10:00:00+09:00", "2027-01-05T10:30:00.000000001+09:00"),
                // 영업시간 외·자정 통과·지난 날짜·범위 밖 마지막 날짜
                Arguments.of("2027-01-05T08:30:00+09:00", "2027-01-05T09:00:00+09:00"),
                Arguments.of("2027-01-05T21:30:00+09:00", "2027-01-05T22:30:00+09:00"),
                Arguments.of("2027-01-05T21:00:00+09:00", "2027-01-06T00:00:00+09:00"),
                Arguments.of("2027-01-04T09:00:00+09:00", "2027-01-04T09:30:00+09:00"),
                Arguments.of("2027-01-19T09:00:00+09:00", "2027-01-19T09:30:00+09:00"));
    }

    @Test
    void requiresTheStartToBeStrictlyAfterServerNow() {
        Instant start = instant("2027-01-05T10:00:00+09:00");
        Instant end = instant("2027-01-05T10:30:00+09:00");
        assertInvalid(start, end, start, rules);
        assertInvalid(start, end, start.plusNanos(1), rules);
        assertThatCode(() -> validator.validate(start, end, start.minusNanos(1), rules))
                .doesNotThrowAnyException();
    }

    @Test
    void countsFourteenSeoulDatesInsteadOfUtcDatesOrElapsedHours() {
        Instant beforeSeoulMidnight = instant("2027-01-05T23:59:59+09:00");
        Instant afterSeoulMidnight = beforeSeoulMidnight.plusSeconds(1);
        Instant start = instant("2027-01-19T09:00:00+09:00");
        Instant end = instant("2027-01-19T09:30:00+09:00");
        assertInvalid(start, end, beforeSeoulMidnight, rules);
        assertThatCode(() -> validator.validate(start, end, afterSeoulMidnight, rules))
                .doesNotThrowAnyException();
        assertThatCode(() -> validator.validate(instant("2027-01-18T21:30:00+09:00"),
                instant("2027-01-18T22:00:00+09:00"), now, rules)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @MethodSource("calendarBoundaries")
    void countsBookingDatesAcrossYearsAndLeapDays(String serverNow, String start, String end, boolean valid) {
        if (valid) {
            assertThatCode(() -> validator.validate(instant(start), instant(end), instant(serverNow), rules))
                    .doesNotThrowAnyException();
        } else {
            assertInvalid(instant(start), instant(end), instant(serverNow), rules);
        }
    }

    static Stream<Arguments> calendarBoundaries() {
        return Stream.of(
                Arguments.of("2027-12-31T08:00:00+09:00", "2028-01-13T09:00:00+09:00", "2028-01-13T09:30:00+09:00", true),
                Arguments.of("2027-12-31T08:00:00+09:00", "2028-01-14T09:00:00+09:00", "2028-01-14T09:30:00+09:00", false),
                Arguments.of("2028-02-20T08:00:00+09:00", "2028-03-04T09:00:00+09:00", "2028-03-04T09:30:00+09:00", true),
                Arguments.of("2028-02-20T08:00:00+09:00", "2028-03-05T09:00:00+09:00", "2028-03-05T09:30:00+09:00", false));
    }

    @Test
    void usesAllSuppliedPolicyValuesWithoutDefaultNumbers() {
        var changed = new ReservationTimeValidator.Rules(
                ZoneId.of("Asia/Seoul"), LocalTime.of(10, 0), LocalTime.of(12, 0), 15, 45, 60, 2);
        assertThatCode(() -> validator.validate(instant("2027-01-06T11:15:00+09:00"),
                instant("2027-01-06T12:00:00+09:00"), now, changed)).doesNotThrowAnyException();
        assertThatCode(() -> validator.validate(instant("2027-01-05T10:00:00+09:00"),
                instant("2027-01-05T11:00:00+09:00"), now, changed)).doesNotThrowAnyException();
        assertInvalid(instant("2027-01-05T09:30:00+09:00"), instant("2027-01-05T10:30:00+09:00"), now, changed);
        assertInvalid(instant("2027-01-05T11:30:00+09:00"), instant("2027-01-05T12:15:00+09:00"), now, changed);
        assertInvalid(instant("2027-01-05T10:00:00+09:00"), instant("2027-01-05T10:30:00+09:00"), now, changed);
        assertInvalid(instant("2027-01-05T10:00:00+09:00"), instant("2027-01-05T11:15:00+09:00"), now, changed);
        assertInvalid(instant("2027-01-07T10:00:00+09:00"), instant("2027-01-07T10:45:00+09:00"), now, changed);
    }

    @Test
    void rejectsMissingOrUnrepresentableTimesWithoutRoundingOrLeakingInternalErrors() {
        Instant start = instant("2027-01-05T10:00:00+09:00");
        Instant end = instant("2027-01-05T10:30:00+09:00");
        assertInvalid(null, end, now, rules);
        assertInvalid(start, null, now, rules);
        assertInvalid(Instant.MIN, end, now, rules);
        assertInvalid(start, Instant.MAX, now, rules);
    }

    @ParameterizedTest
    @MethodSource("invalidPolicies")
    void rejectsInvalidPolicyConfiguration(LocalTime open, LocalTime close,
            int slot, int minimum, int maximum, int days) {
        assertThatThrownBy(() -> new ReservationTimeValidator.Rules(
                ZoneId.of("Asia/Seoul"), open, close, slot, minimum, maximum, days))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> invalidPolicies() {
        return Stream.of(
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(22, 0), 0, 30, 180, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 0, 180, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 60, 30, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 30, 180, 0),
                Arguments.of(LocalTime.of(22, 0), LocalTime.of(9, 0), 30, 30, 180, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(9, 0), 30, 30, 180, 14),
                Arguments.of(LocalTime.of(9, 0, 1), LocalTime.of(22, 0), 30, 30, 180, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(22, 0, 0, 1), 30, 30, 180, 14),
                Arguments.of(LocalTime.of(9, 15), LocalTime.of(22, 0), 30, 30, 180, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(21, 45), 30, 30, 180, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 45, 180, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 30, 75, 14),
                Arguments.of(LocalTime.of(9, 0), LocalTime.of(10, 0), 30, 30, 180, 14));
    }

    @Test
    void requiresTheFacilityTimezoneAndCompleteServerPolicy() {
        assertThatThrownBy(() -> new ReservationTimeValidator.Rules(
                ZoneOffset.UTC, LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 30, 180, 14))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReservationTimeValidator.Rules(
                null, LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 30, 180, 14))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> validator.validate(now, now.plusSeconds(1800), null, rules))
                .isInstanceOf(NullPointerException.class);
    }

    private void assertInvalid(Instant start, Instant end, Instant serverNow, ReservationTimeValidator.Rules policy) {
        assertThatThrownBy(() -> validator.validate(start, end, serverNow, policy))
                .isInstanceOf(InvalidReservationTime.class);
    }

    private static Instant instant(String value) { return OffsetDateTime.parse(value).toInstant(); }
}
