package com.studyroom.reservation.extend;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Objects;

/** 잠금 후 최신 시각을 전달받는 순수 연장 시간 검증. 권한·상태·DB 충돌은 호출자가 검증한다. */
public final class ReservationExtensionTimeValidator {
    /** 공통 서버 설정의 투영. 생성 정책의 최대 길이를 변경하거나 기본값을 만들지 않는다. */
    public record Rules(ZoneId timezone, LocalTime businessOpen, LocalTime businessClose,
                        int slotMinutes, int maxExtensionMinutes, int maxTotalMinutes, int noticeMinutes) {
        public Rules {
            Objects.requireNonNull(timezone, "timezone");
            Objects.requireNonNull(businessOpen, "businessOpen");
            Objects.requireNonNull(businessClose, "businessClose");
            if (!"Asia/Seoul".equals(timezone.getId()) || slotMinutes < 1
                    || maxExtensionMinutes < 1 || maxTotalMinutes < maxExtensionMinutes || noticeMinutes < 1
                    || !businessOpen.isBefore(businessClose)
                    || !onBoundary(businessOpen, slotMinutes) || !onBoundary(businessClose, slotMinutes)
                    || maxExtensionMinutes % slotMinutes != 0 || maxTotalMinutes % slotMinutes != 0
                    || Duration.between(businessOpen, businessClose).compareTo(Duration.ofMinutes(maxTotalMinutes)) < 0) {
                throw new IllegalArgumentException("예약 연장 정책 설정을 확인해 주세요.");
            }
        }
    }

    /**
     * originalEndAt은 최초 확정 종료로 보존된 값이며 currentEndAt으로 대체하면 안 된다.
     * serverNow는 룸·회원 잠금 및 예약 재조회 후 취득한다. [currentEndAt, requestedEndAt)의
     * 다른 예약/제한 충돌은 이 메서드가 조회하지 않으므로 트랜잭션에서 별도로 재검증해야 한다.
     */
    public void validate(Instant startAt, Instant originalEndAt, Instant currentEndAt,
            Instant requestedEndAt, Instant serverNow, Rules rules) {
        Objects.requireNonNull(serverNow, "serverNow");
        Objects.requireNonNull(rules, "rules");
        if (startAt == null || originalEndAt == null || currentEndAt == null || requestedEndAt == null
                || !originalEndAt.isAfter(startAt) || currentEndAt.isBefore(originalEndAt)
                || !requestedEndAt.isAfter(currentEndAt)) {
            throw new InvalidReservationExtension();
        }
        try {
            var start = startAt.atZone(rules.timezone());
            var originalEnd = originalEndAt.atZone(rules.timezone());
            var currentEnd = currentEndAt.atZone(rules.timezone());
            var requestedEnd = requestedEndAt.atZone(rules.timezone());
            if (!start.toLocalDate().equals(originalEnd.toLocalDate())
                    || !start.toLocalDate().equals(currentEnd.toLocalDate())
                    || !start.toLocalDate().equals(requestedEnd.toLocalDate())
                    || start.toLocalTime().isBefore(rules.businessOpen())
                    || requestedEnd.toLocalTime().isAfter(rules.businessClose())
                    || !onBoundary(start.toLocalTime(), rules.slotMinutes())
                    || !onBoundary(originalEnd.toLocalTime(), rules.slotMinutes())
                    || !onBoundary(currentEnd.toLocalTime(), rules.slotMinutes())
                    || !onBoundary(requestedEnd.toLocalTime(), rules.slotMinutes())
                    || Duration.between(originalEndAt, requestedEndAt).compareTo(Duration.ofMinutes(rules.maxExtensionMinutes())) > 0
                    || Duration.between(startAt, requestedEndAt).compareTo(Duration.ofMinutes(rules.maxTotalMinutes())) > 0
                    || Duration.between(serverNow, currentEndAt).compareTo(Duration.ofMinutes(rules.noticeMinutes())) < 0) {
                throw new InvalidReservationExtension();
            }
        } catch (DateTimeException exception) {
            throw new InvalidReservationExtension();
        }
    }

    private static boolean onBoundary(LocalTime time, int slotMinutes) {
        return time.getSecond() == 0 && time.getNano() == 0
                && (time.getHour() * 60 + time.getMinute()) % slotMinutes == 0;
    }
}
