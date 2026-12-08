package com.studyroom.availability;

import java.time.Instant;
import java.util.Objects;

/** 시작 포함·종료 미포함인 시간 구간. 식별자나 예약자 정보는 전달하지 않는다. */
public record TimeRange(Instant startAt, Instant endAt) {
    public TimeRange {
        Objects.requireNonNull(startAt, "startAt");
        Objects.requireNonNull(endAt, "endAt");
        if (!startAt.isBefore(endAt)) throw new IllegalArgumentException("시간 구간은 시작보다 종료가 뒤여야 합니다.");
    }

    public boolean overlaps(TimeRange other) {
        return startAt.isBefore(other.endAt) && endAt.isAfter(other.startAt);
    }
}
