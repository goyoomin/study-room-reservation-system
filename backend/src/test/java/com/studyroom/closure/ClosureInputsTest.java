package com.studyroom.closure;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ClosureInputsTest {
    final ClosureInputs inputs = new ClosureInputs();
    final Instant now = Instant.parse("2027-01-01T00:00:00Z");
    Map<String, Object> input(String start, String end, String reason) {
        return Map.of("roomId", "9007199254740993", "startAt", start, "endAt", end, "reason", reason);
    }
    @Test void allowsAdjacencyBeyondBookingWindowAndExactlyThirtyDays() {
        var data = inputs.create(input("2027-01-02T00:00:00+09:00", "2027-02-01T00:00:00+09:00", "점검"));
        assertThat(data.roomId()).isEqualTo(9007199254740993L);
        assertThatCode(() -> inputs.validateTime(data, now)).doesNotThrowAnyException();
    }
    @Test void rejectsPastOffGridTooLongAndBlankReason() {
        assertThatThrownBy(() -> inputs.create(input("2027-01-02T00:00:00+09:00", "2027-01-02T00:30:00+09:00", "\u00a0\u3000"))).isInstanceOf(ClosureInvalid.class);
        for (var data : java.util.List.of(
            input("2027-01-01T09:00:00+09:00", "2027-01-01T09:30:00+09:00", "점검"),
            input("2027-01-02T00:15:00+09:00", "2027-01-02T01:00:00+09:00", "점검"),
            input("2027-01-02T00:00:00+09:00", "2027-02-01T00:30:00+09:00", "점검"),
            input("2027-01-02T00:00:00+09:00", "2027-01-02T00:00:00+09:00", "점검"))) {
            assertThatThrownBy(() -> inputs.validateTime(inputs.create(data), now)).isInstanceOf(ClosureInvalid.class);
        }
    }
    @Test void rejectsNumericIdsUnknownFieldsAndMissingOffset() {
        assertThatThrownBy(() -> inputs.create(Map.of("roomId", 1, "startAt", "2027-01-02T00:00:00+09:00", "endAt", "2027-01-02T00:30:00+09:00", "reason", "점검"))).isInstanceOf(ClosureInvalid.class);
        assertThatThrownBy(() -> inputs.create(Map.of("roomId", "1", "startAt", "2027-01-02T00:00:00", "endAt", "2027-01-02T00:30:00+09:00", "reason", "점검"))).isInstanceOf(ClosureInvalid.class);
        var extra = new java.util.HashMap<>(input("2027-01-02T00:00:00+09:00", "2027-01-02T00:30:00+09:00", "점검")); extra.put("createdBy", "1");
        assertThatThrownBy(() -> inputs.create(extra)).isInstanceOf(ClosureInvalid.class);
    }
}
