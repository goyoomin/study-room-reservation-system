package com.studyroom.room.admin;

import com.studyroom.common.text.TextNormalizer;
import com.studyroom.room.Room;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

/** A06 요청 값의 순수 검증. 인증·DB·HTTP 처리는 호출자가 담당한다. */
final class RoomAdminInputs {
    private static final Set<String> CREATE = Set.of("name", "location", "capacity", "description", "status");
    private static final Set<String> PATCH = Set.of("name", "location", "capacity", "description");
    private static final Set<String> STATUS = Set.of("status");

    Create create(Map<String, ?> request) {
        keys(request, CREATE);
        return new Create(name(request.get("name")), location(request.get("location")),
                capacity(request.get("capacity")), description(request.get("description")), statusValue(request.get("status")));
    }

    Patch patch(Map<String, ?> request) {
        keys(request, PATCH);
        if (request.isEmpty()) throw invalid("request");
        return new Patch(field(request, "name", this::name), field(request, "location", this::location),
                field(request, "capacity", this::capacity), field(request, "description", this::description));
    }

    Room.Status status(Map<String, ?> request) {
        keys(request, STATUS);
        return statusValue(request.get("status"));
    }

    private void keys(Map<String, ?> request, Set<String> allowed) {
        if (request == null || !allowed.containsAll(request.keySet())) throw invalid("request");
    }

    private String name(Object raw) {
        String value = TextNormalizer.trimBoundaryWhitespace(string(raw, "name"));
        if (length(value) < 1 || length(value) > 50) throw invalid("name");
        return value;
    }

    private String location(Object raw) {
        String value = string(raw, "location");
        if (length(TextNormalizer.trimBoundaryWhitespace(value)) < 1 || length(value) > 100) throw invalid("location");
        return value;
    }

    private String description(Object raw) {
        if (raw == null) return null;
        String value = string(raw, "description");
        if (length(value) > 1000) throw invalid("description");
        return value;
    }

    private int capacity(Object raw) {
        if (!(raw instanceof Number value)) throw invalid("capacity");
        try {
            int number = new BigDecimal(value.toString()).intValueExact();
            if (number < 1 || number > 100) throw invalid("capacity");
            return number;
        } catch (ArithmeticException | NumberFormatException exception) {
            throw invalid("capacity");
        }
    }

    private Room.Status statusValue(Object raw) {
        if (!(raw instanceof String value)) throw invalid("status");
        try { return Room.Status.valueOf(value); }
        catch (IllegalArgumentException exception) { throw invalid("status"); }
    }

    private String string(Object raw, String field) {
        if (!(raw instanceof String value)) throw invalid(field);
        return value;
    }

    private static int length(String value) { return value.codePointCount(0, value.length()); }
    private static RoomAdminInputException invalid(String field) { return new RoomAdminInputException(field); }

    private <T> Field<T> field(Map<String, ?> request, String key, java.util.function.Function<Object, T> parser) {
        return request.containsKey(key) ? new Field<>(true, parser.apply(request.get(key))) : new Field<>(false, null);
    }

    record Field<T>(boolean present, T value) {}
    record Create(String name, String location, int capacity, String description, Room.Status status) {}
    record Patch(Field<String> name, Field<String> location, Field<Integer> capacity, Field<String> description) {}
}
