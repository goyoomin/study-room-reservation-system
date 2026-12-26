package com.studyroom.closure;

import com.studyroom.common.text.TextNormalizer;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;

final class ClosureInputs {
    record Create(long roomId, Instant startAt, Instant endAt, String reason) {}
    Create create(Map<String, ?> request) {
        if (request == null || !request.keySet().equals(Set.of("roomId", "startAt", "endAt", "reason"))) throw new ClosureInvalid();
        long room = id(request.get("roomId"));
        if (!(request.get("reason") instanceof String reason) || TextNormalizer.trimBoundaryWhitespace(reason).isEmpty()
                || reason.codePointCount(0, reason.length()) > 200) throw new ClosureInvalid();
        return new Create(room, time(request.get("startAt")), time(request.get("endAt")), reason);
    }
    void validateTime(Create input, Instant now) {
        var start = input.startAt().atZone(ZoneId.of("Asia/Seoul"));
        var end = input.endAt().atZone(ZoneId.of("Asia/Seoul"));
        if (!input.startAt().isAfter(now) || !input.endAt().isAfter(input.startAt()) || !boundary(start) || !boundary(end)) throw new ClosureInvalid();
    }
    private boolean boundary(java.time.ZonedDateTime time) { return time.getSecond() == 0 && time.getNano() == 0; }
    private Instant time(Object value) {
        if (!(value instanceof String text)) throw new ClosureInvalid();
        try { return OffsetDateTime.parse(text).toInstant(); }
        catch (DateTimeParseException error) { throw new ClosureInvalid(); }
    }
    static long id(Object value) {
        if (!(value instanceof String text) || !text.matches("[1-9][0-9]*")) throw new ClosureInvalid();
        try { return Long.parseLong(text); }
        catch (NumberFormatException error) { throw new ClosureInvalid(); }
    }
}
final class ClosureInvalid extends RuntimeException {}
final class ClosureMissing extends RuntimeException {}
final class ClosureRoomInactive extends RuntimeException {}
final class ClosureConflict extends RuntimeException {}
