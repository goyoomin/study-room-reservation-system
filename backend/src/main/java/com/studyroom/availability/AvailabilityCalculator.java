package com.studyroom.availability;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** DB 조회·전역 시계 없이, 전달받은 활성 점유 구간으로 가용 슬롯을 계산한다. */
public final class AvailabilityCalculator {
    /** 서버 공통 정책에서 필요한 항목만 전달하는 입력 값이며 기본 설정을 만들지 않는다. */
    public record Schedule(ZoneId timezone, LocalTime opensAt, LocalTime closesAt,
                           int slotMinutes, int bookingWindowDays) {
        public Schedule {
            Objects.requireNonNull(timezone, "timezone");
            Objects.requireNonNull(opensAt, "opensAt");
            Objects.requireNonNull(closesAt, "closesAt");
            if (!"Asia/Seoul".equals(timezone.getId()) || slotMinutes < 1 || bookingWindowDays < 1 || !opensAt.isBefore(closesAt)
                    || opensAt.getSecond() != 0 || opensAt.getNano() != 0
                    || closesAt.getSecond() != 0 || closesAt.getNano() != 0
                    || opensAt.toSecondOfDay() / 60 % slotMinutes != 0
                    || closesAt.toSecondOfDay() / 60 % slotMinutes != 0
                    || Duration.between(opensAt, closesAt).toMinutes() < slotMinutes) {
                throw new IllegalArgumentException("영업시간·예약 단위·예약 가능 기간 설정을 확인해 주세요.");
            }
        }
    }

    public List<TimeRange> calculate(LocalDate date, Instant serverNow, Schedule schedule,
            List<TimeRange> activeReservations, List<TimeRange> activeClosures) {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(serverNow, "serverNow");
        Objects.requireNonNull(schedule, "schedule");
        var reservations = List.copyOf(activeReservations);
        var closures = List.copyOf(activeClosures);
        LocalDate today = serverNow.atZone(schedule.timezone()).toLocalDate();
        long daysAhead = ChronoUnit.DAYS.between(today, date);
        if (daysAhead < 0 || daysAhead >= schedule.bookingWindowDays()) throw new AvailabilityDateOutOfRange();

        var available = new ArrayList<TimeRange>();
        LocalDateTime close = date.atTime(schedule.closesAt());
        for (LocalDateTime start = date.atTime(schedule.opensAt()); start.isBefore(close);
                start = start.plusMinutes(schedule.slotMinutes())) {
            LocalDateTime end = start.plusMinutes(schedule.slotMinutes());
            if (end.isAfter(close)) break;
            var slot = new TimeRange(start.atZone(schedule.timezone()).toInstant(), end.atZone(schedule.timezone()).toInstant());
            if (slot.startAt().isAfter(serverNow)
                    && reservations.stream().noneMatch(slot::overlaps)
                    && closures.stream().noneMatch(slot::overlaps)) {
                available.add(slot);
            }
        }
        return List.copyOf(available);
    }
}
