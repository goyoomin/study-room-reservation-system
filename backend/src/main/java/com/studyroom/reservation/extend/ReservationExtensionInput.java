package com.studyroom.reservation.extend;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/** 증분과 원본 종료를 받지 않고 절대 종료 시각 하나만 검증한다. */
public record ReservationExtensionInput(Instant endAt) {
    public static ReservationExtensionInput parse(JsonNode body) {
        if (body==null || !body.isObject() || body.size()!=1 || !body.path("endAt").isString()) throw ExtensionFailure.invalid();
        String raw=body.get("endAt").stringValue();
        if (!raw.matches("(?i)[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,9})?(?:Z|[+-][0-9]{2}:[0-9]{2})")) throw ExtensionFailure.invalid();
        try { return new ReservationExtensionInput(OffsetDateTime.parse(raw).toInstant()); }
        catch (DateTimeParseException exception) { throw ExtensionFailure.invalid(); }
    }
    public static long id(String raw) {
        if(raw==null || !raw.matches("[1-9][0-9]{0,18}")) throw ExtensionFailure.invalid();
        try { return Long.parseLong(raw); } catch(NumberFormatException exception) { throw ExtensionFailure.invalid(); }
    }
}
