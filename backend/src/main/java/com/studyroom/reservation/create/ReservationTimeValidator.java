package com.studyroom.reservation.create;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** 서버 정책과 잠금 이후의 서버 시각을 전달받는 순수 예약 시간 검증기. */
public final class ReservationTimeValidator {
    /** 공통 서버 설정의 입력 투영이며 기본 정책값을 생성하지 않는다. */
    public record Rules(ZoneId timezone, LocalTime businessOpen, LocalTime businessClose,
                        int slotMinutes, int minReservationMinutes,
                        int maxReservationMinutes, int bookingWindowDays) {
        public Rules {
            Objects.requireNonNull(timezone, "timezone");
            Objects.requireNonNull(businessOpen, "businessOpen");
            Objects.requireNonNull(businessClose, "businessClose");
            if (!"Asia/Seoul".equals(timezone.getId()) || slotMinutes < 1
                    || minReservationMinutes < 1 || maxReservationMinutes < minReservationMinutes
                    || bookingWindowDays < 1 || !businessOpen.isBefore(businessClose)
                    || !onBoundary(businessOpen, slotMinutes) || !onBoundary(businessClose, slotMinutes)
                    || minReservationMinutes % slotMinutes != 0 || maxReservationMinutes % slotMinutes != 0
                    || Duration.between(businessOpen, businessClose).toMinutes() < maxReservationMinutes) {
                throw new IllegalArgumentException("예약 시간 정책 설정을 확인해 주세요.");
            }
        }
    }

    public void validate(Instant startAt, Instant endAt, Instant serverNow, Rules rules) {
        Objects.requireNonNull(serverNow, "serverNow");
        Objects.requireNonNull(rules, "rules");
        if (startAt == null || endAt == null || !startAt.isAfter(serverNow) || !endAt.isAfter(startAt)) {
            throw new InvalidReservationTime();
        }

        var today = serverNow.atZone(rules.timezone()).toLocalDate();
        try {
            var start = startAt.atZone(rules.timezone());
            var end = endAt.atZone(rules.timezone());
            long daysAhead = ChronoUnit.DAYS.between(today, start.toLocalDate());
            Duration duration = Duration.between(startAt, endAt);
            if (!start.toLocalDate().equals(end.toLocalDate())
                    || daysAhead < 0 || daysAhead >= rules.bookingWindowDays()
                    || start.toLocalTime().isBefore(rules.businessOpen())
                    || end.toLocalTime().isAfter(rules.businessClose())
                    || !onBoundary(start.toLocalTime(), rules.slotMinutes())
                    || !onBoundary(end.toLocalTime(), rules.slotMinutes())
                    || duration.compareTo(Duration.ofMinutes(rules.minReservationMinutes())) < 0
                    || duration.compareTo(Duration.ofMinutes(rules.maxReservationMinutes())) > 0) {
                throw new InvalidReservationTime();
            }
        } catch (DateTimeException exception) {
            // Instant의 범위가 서울 날짜로 변환 가능한 범위보다 넓다.
            throw new InvalidReservationTime();
        }
    }

    private static boolean onBoundary(LocalTime time, int slotMinutes) {
        return time.getSecond() == 0 && time.getNano() == 0
                && (time.getHour() * 60 + time.getMinute()) % slotMinutes == 0;
    }
}
