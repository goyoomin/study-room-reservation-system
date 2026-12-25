package com.studyroom.closure;

import com.studyroom.room.Room;
import com.studyroom.room.locking.RoomWriteLock;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class ClosureService {
    private static final String COLUMNS = "id,room_id,start_at,end_at,reason,status,created_by,released_by,created_at,updated_at,released_at";
    private final JdbcTemplate jdbc;
    private final RoomWriteLock roomLock;
    private final Clock clock;
    private final ClosureInputs inputs = new ClosureInputs();
    ClosureService(JdbcTemplate jdbc, RoomWriteLock roomLock, Clock clock) { this.jdbc = jdbc; this.roomLock = roomLock; this.clock = clock; }

    @Transactional(readOnly = true)
    public Page list(int page, int size, Long room, String status) {
        String filter = " WHERE (?::bigint IS NULL OR room_id=?) AND (?::varchar IS NULL OR status=?)";
        long total = jdbc.queryForObject("SELECT count(*) FROM closures" + filter, Long.class, room, room, status, status);
        var result = jdbc.query("SELECT " + COLUMNS + " FROM closures" + filter + " ORDER BY start_at,id LIMIT ? OFFSET ?",
                (row, number) -> map(row), room, room, status, status, size, (long) page * size);
        return new Page(result, page, size, total);
    }
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Data create(long actor, ClosureInputs.Create input) {
        var room = roomLock.lock(input.roomId());
        if (room.status() != Room.Status.ACTIVE) throw new ClosureRoomInactive();
        Instant now = clock.instant();
        inputs.validateTime(input, now);
        var start = input.startAt().atOffset(ZoneOffset.UTC); var end = input.endAt().atOffset(ZoneOffset.UTC);
        Boolean overlaps = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM reservations WHERE room_id=? AND status='ACTIVE' AND start_at < ? AND end_at > ?)
                    OR EXISTS(SELECT 1 FROM closures WHERE room_id=? AND status='ACTIVE' AND start_at < ? AND end_at > ?)
                """, Boolean.class, input.roomId(), end, start, input.roomId(), end, start);
        if (Boolean.TRUE.equals(overlaps)) throw new ClosureConflict();
        long id = jdbc.queryForObject("""
                INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status,created_at,updated_at)
                VALUES (?,?,?,?,?,'ACTIVE',?,?) RETURNING id
                """, Long.class, input.roomId(), actor, start, end, input.reason(), now.atOffset(ZoneOffset.UTC), now.atOffset(ZoneOffset.UTC));
        audit(actor, "CLOSURE_CREATED", id);
        return find(id);
    }
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void release(long actor, long id) {
        var rooms = jdbc.query("SELECT room_id FROM closures WHERE id=?", (row, number) -> row.getLong(1), id);
        if (rooms.isEmpty()) throw new ClosureMissing();
        roomLock.lock(rooms.getFirst());
        var current = find(id);
        if (current.status().equals("RELEASED")) return;
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        jdbc.update("UPDATE closures SET status='RELEASED',released_by=?,released_at=?,updated_at=? WHERE id=?", actor, now, now, id);
        audit(actor, "CLOSURE_RELEASED", id);
    }
    private void audit(long actor, String action, long id) {
        jdbc.update("INSERT INTO audit_logs(actor_id,actor_type,action,resource_type,resource_id,changes) VALUES (?,'MEMBER',?,'CLOSURE',?, '{}'::jsonb)", actor, action, id);
    }
    private Data find(long id) {
        var rows = jdbc.query("SELECT " + COLUMNS + " FROM closures WHERE id=?", (row, number) -> map(row), id);
        if (rows.isEmpty()) throw new ClosureMissing();
        return rows.getFirst();
    }
    private static Instant instant(ResultSet row, String name) throws SQLException {
        OffsetDateTime value = row.getObject(name, OffsetDateTime.class); return value == null ? null : value.toInstant();
    }
    private static Data map(ResultSet row) throws SQLException {
        Long released = row.getObject("released_by", Long.class);
        return new Data(Long.toString(row.getLong("id")), Long.toString(row.getLong("room_id")), instant(row, "start_at"), instant(row, "end_at"),
                row.getString("reason"), row.getString("status"), Long.toString(row.getLong("created_by")), released == null ? null : released.toString(),
                instant(row, "created_at"), instant(row, "updated_at"), instant(row, "released_at"));
    }
    record Data(String id, String roomId, Instant startAt, Instant endAt, String reason, String status,
                String createdBy, String releasedBy, Instant createdAt, Instant updatedAt, Instant releasedAt) {}
    record Page(List<Data> content, int page, int size, long totalElements) { Page { content = List.copyOf(content); } }
}
