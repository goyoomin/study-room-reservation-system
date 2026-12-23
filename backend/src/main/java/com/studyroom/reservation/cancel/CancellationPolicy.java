package com.studyroom.reservation.cancel;

import java.time.Instant;
import java.util.Objects;

/** 소유권 확인과 룸 잠금·최신 예약 재조회 이후에만 호출하는 취소 판단. */
public final class CancellationPolicy {
    public enum Decision { CANCEL, ALREADY_CANCELLED, ALREADY_STARTED }

    /** now는 잠금 획득 이후 서버에서 취득하며, 이미 취소한 예약의 반복 요청을 우선한다. */
    public Decision decide(boolean cancelled, Instant startAt, Instant now) {
        Objects.requireNonNull(startAt, "startAt");
        Objects.requireNonNull(now, "now");
        if (cancelled) return Decision.ALREADY_CANCELLED;
        return startAt.isAfter(now) ? Decision.CANCEL : Decision.ALREADY_STARTED;
    }
}
