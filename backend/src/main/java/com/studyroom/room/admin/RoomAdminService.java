package com.studyroom.room.admin;

import com.studyroom.room.locking.RoomWriteLock;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 내부 DB 작업. actorId는 인증된 ADMIN 세션에서 전달한다. */
@Service
class RoomAdminService {
    private static final String COLUMNS = "id,name,location,capacity,description,status,created_at,updated_at";
    private final JdbcTemplate jdbc;
    private final RoomWriteLock roomLock;
    private final Clock clock;
    private final RoomAdminInputs inputs = new RoomAdminInputs();

    RoomAdminService(JdbcTemplate jdbc, RoomWriteLock roomLock, Clock clock) {
        this.jdbc = jdbc; this.roomLock = roomLock; this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page list(int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new RoomAdminInputException("page");
        long total = jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class);
        var rooms = jdbc.query("SELECT " + COLUMNS + " FROM rooms ORDER BY id LIMIT ? OFFSET ?",
                (row, index) -> map(row), size, (long) page * size);
        return new Page(rooms, page, size, total);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RoomData create(long actorId, Map<String, ?> request) {
        requireActor(actorId);
        var input = inputs.create(request);
        long id = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,description,status) VALUES (?,?,?,?,?) RETURNING id",
                Long.class, input.name(), input.location(), input.capacity(), input.description(), input.status().name());
        audit(actorId, "ROOM_CREATED", id, List.of("name", "location", "capacity", "description", "status"));
        return read(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RoomData patch(long actorId, long roomId, Map<String, ?> request) {
        requireActor(actorId);
        var input = inputs.patch(request);
        roomLock.lock(roomId);
        var current = read(roomId);
        Instant now = clock.instant();
        int capacity = input.capacity().present() ? input.capacity().value() : current.capacity();
        if (capacity < current.capacity() && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM reservations WHERE room_id=? AND status='ACTIVE'
                    AND end_at > ? AND attendee_count > ?)
                """, Boolean.class, roomId, now.atOffset(ZoneOffset.UTC), capacity))) {
            throw new RoomCapacityConflict();
        }
        String name = input.name().present() ? input.name().value() : current.name();
        String location = input.location().present() ? input.location().value() : current.location();
        String description = input.description().present() ? input.description().value() : current.description();
        var fields = new ArrayList<String>();
        if (!Objects.equals(name, current.name())) fields.add("name");
        if (!Objects.equals(location, current.location())) fields.add("location");
        if (capacity != current.capacity()) fields.add("capacity");
        if (!Objects.equals(description, current.description())) fields.add("description");
        if (fields.isEmpty()) return current;
        jdbc.update("UPDATE rooms SET name=?,location=?,capacity=?,description=?,updated_at=? WHERE id=?",
                name, location, capacity, description, now.atOffset(ZoneOffset.UTC), roomId);
        audit(actorId, "ROOM_UPDATED", roomId, fields);
        return read(roomId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RoomData changeStatus(long actorId, long roomId, Map<String, ?> request) {
        requireActor(actorId);
        String status = inputs.status(request).name();
        roomLock.lock(roomId);
        var current = read(roomId);
        if (current.status().equals(status)) return current;
        jdbc.update("UPDATE rooms SET status=?,updated_at=? WHERE id=?", status, clock.instant().atOffset(ZoneOffset.UTC), roomId);
        audit(actorId, "ROOM_STATUS_CHANGED", roomId, List.of("status"));
        return read(roomId);
    }

    private RoomData read(long id) {
        return jdbc.queryForObject("SELECT " + COLUMNS + " FROM rooms WHERE id=?", (row, index) -> map(row), id);
    }

    private static RoomData map(java.sql.ResultSet row) throws java.sql.SQLException {
        return new RoomData(row.getLong("id"), row.getString("name"), row.getString("location"), row.getInt("capacity"),
                row.getString("description"), row.getString("status"),
                row.getObject("created_at", OffsetDateTime.class).toInstant(), row.getObject("updated_at", OffsetDateTime.class).toInstant());
    }

    private void audit(long actor, String action, long id, List<String> fields) {
        jdbc.update("""
                INSERT INTO audit_logs(actor_id,actor_type,action,resource_type,resource_id,changes)
                VALUES (?,'MEMBER',?,'ROOM',?,jsonb_build_object('changedFields',to_jsonb(string_to_array(?, ','))))
                """, actor, action, id, String.join(",", fields));
    }

    private static void requireActor(long actorId) {
        if (actorId < 1) throw new IllegalArgumentException("인증된 작업자가 필요합니다.");
    }

    record RoomData(long id, String name, String location, int capacity, String description, String status,
                    Instant createdAt, Instant updatedAt) {}
    record Page(List<RoomData> content, int page, int size, long totalElements) {
        Page { content = List.copyOf(content); }
    }
}
