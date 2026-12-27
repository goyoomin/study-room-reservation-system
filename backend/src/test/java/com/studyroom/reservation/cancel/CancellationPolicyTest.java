package com.studyroom.reservation.cancel;

import static com.studyroom.reservation.cancel.CancellationPolicy.Decision.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class CancellationPolicyTest {
    private final CancellationPolicy policy = new CancellationPolicy();
    private final Instant start = Instant.parse("2026-12-20T01:00:00Z");

    @Test void activeReservationCanBeCancelledUntilImmediatelyBeforeStart() {
        assertThat(policy.decide(false, start, start.minusNanos(1))).isEqualTo(CANCEL);
    }
    @Test void activeReservationCannotBeCancelledAtOrAfterStart() {
        assertThat(policy.decide(false, start, start)).isEqualTo(ALREADY_STARTED);
        assertThat(policy.decide(false, start, start.plusNanos(1))).isEqualTo(ALREADY_STARTED);
    }
    @Test void alreadyCancelledRemainsIdempotentEvenAfterStart() {
        assertThat(policy.decide(true, start, start.plusSeconds(3600))).isEqualTo(ALREADY_CANCELLED);
    }
    @Test void missingServerTimeOrStartIsAProgrammingError() {
        assertThatNullPointerException().isThrownBy(() -> policy.decide(false, null, start));
        assertThatNullPointerException().isThrownBy(() -> policy.decide(false, start, null));
    }
}
