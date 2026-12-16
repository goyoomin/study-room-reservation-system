package com.studyroom.reservation.create;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/** JSON 타입과 추가 필드까지 명시적으로 검증해 숫자→문자열 강제 변환을 허용하지 않는다. */
public record ReservationInput(long roomId, Instant startAt, Instant endAt, int attendeeCount) {
    public static ReservationInput parse(JsonNode body) {
        if (body == null || !body.isObject() || body.size() != 4
                || !body.path("roomId").isString() || !body.path("startAt").isString()
                || !body.path("endAt").isString() || !body.path("attendeeCount").isIntegralNumber()
                || !body.path("attendeeCount").canConvertToInt()) throw ReservationFailure.invalid();
        String id = body.get("roomId").stringValue();
        int count = body.get("attendeeCount").intValue();
        if (!id.matches("[1-9][0-9]{0,18}") || count < 1 || count > 100) throw ReservationFailure.invalid();
        try {
            return new ReservationInput(Long.parseLong(id), OffsetDateTime.parse(body.get("startAt").stringValue()).toInstant(),
                    OffsetDateTime.parse(body.get("endAt").stringValue()).toInstant(), count);
        } catch (NumberFormatException | DateTimeParseException exception) {
            throw ReservationFailure.invalid();
        }
    }
}
