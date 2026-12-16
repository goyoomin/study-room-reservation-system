package com.studyroom.availability;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AvailabilityCalculatorTest {
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    static final Instant BEFORE_OPEN = time("2026-12-07T08:00");
    final AvailabilityCalculator calculator = new AvailabilityCalculator();
    final AvailabilityCalculator.Schedule schedule = new AvailabilityCalculator.Schedule(
            SEOUL, LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 14);

    @Test void returnsAllTwentySixSlotsBetweenOpeningAndClosing() {
        var slots = calculate(TODAY, BEFORE_OPEN, List.of(), List.of());
        assertThat(slots).hasSize(26);
        assertThat(slots.getFirst()).isEqualTo(range("2026-12-07T09:00", "2026-12-07T09:30"));
        assertThat(slots.getLast()).isEqualTo(range("2026-12-07T21:30", "2026-12-07T22:00"));
        assertThat(slots).allSatisfy(slot -> assertThat(Duration.between(slot.startAt(), slot.endAt())).isEqualTo(Duration.ofMinutes(30)));
    }

    @Test void excludesStartEqualToServerNow() {
        var slots = calculate(TODAY, time("2026-12-07T09:00"), List.of(), List.of());
        assertThat(slots).hasSize(25);
        assertThat(slots.getFirst().startAt()).isEqualTo(time("2026-12-07T09:30"));
    }

    @Test void preservesNanosecondBoundaryWhenComparingNow() {
        assertThat(calculate(TODAY, time("2026-12-07T09:00").minusNanos(1), List.of(), List.of())).hasSize(26);
        assertThat(calculate(TODAY, time("2026-12-07T09:30").minusNanos(1), List.of(), List.of())).hasSize(25);
        assertThat(calculate(TODAY, time("2026-12-07T09:30"), List.of(), List.of())).hasSize(24);
        assertThat(calculate(TODAY, time("2026-12-07T09:30").plusNanos(1), List.of(), List.of())).hasSize(24);
    }

    @Test void returnsEmptyAtOrAfterLastSlotStart() {
        assertThat(calculate(TODAY, time("2026-12-07T21:30"), List.of(), List.of())).isEmpty();
        assertThat(calculate(TODAY, time("2026-12-07T22:00"), List.of(), List.of())).isEmpty();
    }

    @Test void activeReservationExcludesOverlapsButAllowsAdjacentSlots() {
        var slots = calculate(TODAY, BEFORE_OPEN, List.of(range("2026-12-07T10:00", "2026-12-07T11:00")), List.of());
        assertThat(slots).hasSize(24)
                .contains(range("2026-12-07T09:30", "2026-12-07T10:00"), range("2026-12-07T11:00", "2026-12-07T11:30"))
                .doesNotContain(range("2026-12-07T10:00", "2026-12-07T10:30"), range("2026-12-07T10:30", "2026-12-07T11:00"));
    }

    @Test void activeClosureExcludesOverlaps() {
        var slots = calculate(TODAY, BEFORE_OPEN, List.of(), List.of(range("2026-12-07T10:30", "2026-12-07T11:30")));
        assertThat(slots).hasSize(24).doesNotContain(range("2026-12-07T10:30", "2026-12-07T11:00"), range("2026-12-07T11:00", "2026-12-07T11:30"));
    }

    @Test void partialOverlapBlocksEachTouchedSlotWithoutRoundingInput() {
        var slots = calculate(TODAY, BEFORE_OPEN, List.of(range("2026-12-07T10:15", "2026-12-07T10:45")), List.of());
        assertThat(slots).hasSize(24).doesNotContain(range("2026-12-07T10:00", "2026-12-07T10:30"), range("2026-12-07T10:30", "2026-12-07T11:00"));
    }

    @Test void nanosecondOverlapIsNotMistakenForAdjacency() {
        var occupied = new TimeRange(time("2026-12-07T10:00").minusNanos(1), time("2026-12-07T10:00").plusNanos(1));
        var slots = calculate(TODAY, BEFORE_OPEN, List.of(occupied), List.of());
        assertThat(slots).hasSize(24).doesNotContain(range("2026-12-07T09:30", "2026-12-07T10:00"), range("2026-12-07T10:00", "2026-12-07T10:30"));
    }

    @Test void closureBeginningOnPreviousDayBlocksOnlyIntersectingMorning() {
        var slots = calculate(TODAY, BEFORE_OPEN, List.of(), List.of(range("2026-12-06T20:00", "2026-12-07T10:00")));
        assertThat(slots).hasSize(24);
        assertThat(slots.getFirst().startAt()).isEqualTo(time("2026-12-07T10:00"));
    }

    @Test void closureEndingOnNextDayBlocksOnlyIntersectingEvening() {
        var slots = calculate(TODAY, BEFORE_OPEN, List.of(), List.of(range("2026-12-07T21:00", "2026-12-08T10:00")));
        assertThat(slots).hasSize(24);
        assertThat(slots.getLast().endAt()).isEqualTo(time("2026-12-07T21:00"));
    }

    @Test void allDayClosureReturnsNoSlots() {
        assertThat(calculate(TODAY, BEFORE_OPEN, List.of(), List.of(range("2026-12-06T20:00", "2026-12-08T10:00")))).isEmpty();
    }

    @Test void intervalsOutsideBusinessHoursAndOnOtherDaysDoNotBlock() {
        var closures = List.of(range("2026-12-07T07:00", "2026-12-07T09:00"), range("2026-12-07T22:00", "2026-12-08T09:00"));
        var reservations = List.of(range("2026-12-06T10:00", "2026-12-06T11:00"), range("2026-12-08T10:00", "2026-12-08T11:00"));
        assertThat(calculate(TODAY, BEFORE_OPEN, reservations, closures)).hasSize(26);
    }

    @Test void overlappingDuplicatedOrUnsortedIntervalsHaveSameUnion() {
        var a = range("2026-12-07T10:00", "2026-12-07T11:00");
        var b = range("2026-12-07T10:30", "2026-12-07T12:00");
        var expected = calculate(TODAY, BEFORE_OPEN, List.of(range("2026-12-07T10:00", "2026-12-07T12:00")), List.of());
        assertThat(calculate(TODAY, BEFORE_OPEN, List.of(b, a, a), List.of(b))).isEqualTo(expected).hasSize(22);
    }

    @Test void lastAllowedDateIsIncludedAndFollowingDateRejected() {
        assertThat(calculate(TODAY.plusDays(13), BEFORE_OPEN, List.of(), List.of())).hasSize(26);
        assertThatThrownBy(() -> calculate(TODAY.plusDays(14), BEFORE_OPEN, List.of(), List.of())).isInstanceOf(AvailabilityDateOutOfRange.class);
        assertThatThrownBy(() -> calculate(TODAY.minusDays(1), BEFORE_OPEN, List.of(), List.of())).isInstanceOf(AvailabilityDateOutOfRange.class);
    }

    @Test void bookingDateUsesSeoulMidnightRatherThanUtcDate() {
        Instant seoulMidnight = Instant.parse("2026-12-07T15:00:00Z");
        assertThatThrownBy(() -> calculate(TODAY, seoulMidnight, List.of(), List.of())).isInstanceOf(AvailabilityDateOutOfRange.class);
        assertThat(calculate(TODAY.plusDays(1), seoulMidnight, List.of(), List.of())).hasSize(26);
        assertThat(calculate(TODAY.plusDays(14), seoulMidnight, List.of(), List.of())).hasSize(26);
        assertThatThrownBy(() -> calculate(TODAY.plusDays(15), seoulMidnight, List.of(), List.of())).isInstanceOf(AvailabilityDateOutOfRange.class);
    }

    @Test void allowedDatesCrossYearAndMonthBoundaries() {
        Instant now = Instant.parse("2026-12-31T15:00:00Z");
        assertThat(calculate(LocalDate.of(2027, 1, 14), now, List.of(), List.of())).hasSize(26);
        assertThatThrownBy(() -> calculate(LocalDate.of(2027, 1, 15), now, List.of(), List.of())).isInstanceOf(AvailabilityDateOutOfRange.class);
    }

    @Test void scheduleValuesComeFromCallerRatherThanServiceDefaults() {
        var different = new AvailabilityCalculator.Schedule(SEOUL, LocalTime.of(10, 0), LocalTime.of(14, 0), 60, 7);
        var slots = calculator.calculate(TODAY, BEFORE_OPEN, different, List.of(), List.of());
        assertThat(slots).hasSize(4);
        assertThat(slots.getFirst()).isEqualTo(range("2026-12-07T10:00", "2026-12-07T11:00"));
        assertThat(slots.getLast()).isEqualTo(range("2026-12-07T13:00", "2026-12-07T14:00"));
        assertThatThrownBy(() -> calculator.calculate(TODAY.plusDays(7), BEFORE_OPEN, different, List.of(), List.of())).isInstanceOf(AvailabilityDateOutOfRange.class);
    }

    @Test void resultIsImmutableAndCallerListsAreNotMutated() {
        var later = range("2026-12-07T13:00", "2026-12-07T14:00");
        var earlier = range("2026-12-07T10:00", "2026-12-07T11:00");
        var reservations = new ArrayList<>(List.of(later, earlier));
        var slots = calculate(TODAY, BEFORE_OPEN, reservations, List.of());
        assertThatThrownBy(slots::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThat(reservations).containsExactly(later, earlier);
    }

    @Test void rejectsEmptyReversedAndMissingRangeEndpoints() {
        assertThatThrownBy(() -> new TimeRange(BEFORE_OPEN, BEFORE_OPEN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TimeRange(BEFORE_OPEN.plusSeconds(1), BEFORE_OPEN)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TimeRange(null, BEFORE_OPEN)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new TimeRange(BEFORE_OPEN, null)).isInstanceOf(NullPointerException.class);
    }

    @Test void rejectsTimezoneOutsideAgreedSeoulPolicy() {
        assertThatThrownBy(() -> new AvailabilityCalculator.Schedule(ZoneId.of("America/New_York"), LocalTime.of(1, 0), LocalTime.of(4, 0), 30, 14))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AvailabilityCalculator.Schedule(ZoneOffset.UTC, LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 14))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void rejectsInvalidOrMisalignedSchedules() {
        assertThatThrownBy(() -> new AvailabilityCalculator.Schedule(SEOUL, LocalTime.of(22, 0), LocalTime.of(9, 0), 30, 14)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AvailabilityCalculator.Schedule(SEOUL, LocalTime.of(9, 0), LocalTime.of(22, 0), 0, 14)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AvailabilityCalculator.Schedule(SEOUL, LocalTime.of(9, 0), LocalTime.of(22, 0), 30, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AvailabilityCalculator.Schedule(SEOUL, LocalTime.of(9, 15), LocalTime.of(22, 0), 30, 14)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AvailabilityCalculator.Schedule(SEOUL, LocalTime.of(9, 0, 1), LocalTime.of(22, 0), 30, 14)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AvailabilityCalculator.Schedule(SEOUL, LocalTime.of(9, 0), LocalTime.of(22, 0, 0, 1), 30, 14)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void matchesDiscreteOccupancyOracleForTwoHundredSeededDays() {
        var random = new Random(20261207L);
        Instant opening = time("2026-12-07T09:00");
        for (int sample=0; sample<200; sample++) {
            boolean[] blocked = new boolean[26];
            List<TimeRange> reservations = new ArrayList<>(), closures = new ArrayList<>();
            for (int n=0;n<10;n++) {
                int from = random.nextInt(42)-8, to = from+1+random.nextInt(8);
                var interval = new TimeRange(opening.plusSeconds(from*1800L), opening.plusSeconds(to*1800L));
                (n%2==0 ? reservations : closures).add(interval);
                for (int index=Math.max(0,from); index<Math.min(26,to); index++) blocked[index]=true;
            }
            var expected = new ArrayList<Instant>();
            for (int index=0;index<26;index++) if (!blocked[index]) expected.add(opening.plusSeconds(index*1800L));
            assertThat(calculate(TODAY, BEFORE_OPEN, reservations, closures).stream().map(TimeRange::startAt).toList())
                    .as("sample %s", sample).isEqualTo(expected);
        }
    }

    private List<TimeRange> calculate(LocalDate date, Instant now, List<TimeRange> reservations, List<TimeRange> closures) {
        return calculator.calculate(date, now, schedule, reservations, closures);
    }
    private static Instant time(String local) { return LocalDateTime.parse(local).atZone(SEOUL).toInstant(); }
    private static TimeRange range(String start, String end) { return new TimeRange(time(start), time(end)); }
}
