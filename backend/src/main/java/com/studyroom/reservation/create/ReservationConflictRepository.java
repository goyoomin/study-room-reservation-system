package com.studyroom.reservation.create;

import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class ReservationConflictRepository {
    private final JdbcTemplate jdbc;
    ReservationConflictRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    void lockMember(long memberId) {
        jdbc.queryForObject("SELECT id FROM members WHERE id = ? FOR UPDATE", Long.class, memberId);
    }
    String roomName(long roomId) { return jdbc.queryForObject("SELECT name FROM rooms WHERE id = ?", String.class, roomId); }
    boolean roomOverlaps(long roomId, Instant start, Instant end) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM reservations WHERE room_id=? AND status='ACTIVE' AND start_at < ? AND end_at > ?)
                    OR EXISTS(SELECT 1 FROM closures WHERE room_id=? AND status='ACTIVE' AND start_at < ? AND end_at > ?)
                """, Boolean.class, roomId, end.atOffset(ZoneOffset.UTC), start.atOffset(ZoneOffset.UTC),
                roomId, end.atOffset(ZoneOffset.UTC), start.atOffset(ZoneOffset.UTC)));
    }
    boolean memberOverlaps(long memberId, Instant start, Instant end) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM reservations WHERE member_id=? AND status='ACTIVE' AND start_at < ? AND end_at > ?)
                """, Boolean.class, memberId, end.atOffset(ZoneOffset.UTC), start.atOffset(ZoneOffset.UTC)));
    }
}
