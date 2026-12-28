package com.studyroom.reservation.mine;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 본인 예약만 조회한다. 룸이 비활성이어도 예약과 현재 룸 이름을 보존한다. */
@Service
class MyReservationQuery {
    private static final String FIELDS = "r.id,r.member_id,r.room_id,room.name AS room_name,r.start_at,r.end_at,COALESCE(r.original_end_at,r.end_at) AS original_end_at,r.attendee_count,r.status,r.created_at,r.updated_at,r.cancelled_at,r.cancelled_by";
    private final JdbcTemplate jdbc;
    MyReservationQuery(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    Page list(long memberId, int page, int size, String status) {
        // count와 page가 동일 SQL 스냅샷을 보며 범위 밖 페이지에도 전체 개수를 반환한다.
        String sql = "WITH filtered AS (SELECT " + FIELDS + " FROM reservations r JOIN rooms room ON room.id=r.room_id "
                + "WHERE r.member_id=? AND (? = '' OR r.status=?)), "
                + "total AS (SELECT count(*) AS total FROM filtered) "
                + "SELECT page.*, total.total FROM total LEFT JOIN LATERAL "
                + "(SELECT * FROM filtered ORDER BY start_at DESC,id DESC LIMIT ? OFFSET ?) page ON true "
                + "ORDER BY page.start_at DESC NULLS LAST,page.id DESC NULLS LAST";
        var content = new ArrayList<Reservation>();
        long[] total = {0};
        jdbc.query(sql, rs -> {
            total[0] = rs.getLong("total");
            if (rs.getObject("id") != null) content.add(map(rs));
        }, memberId, status == null ? "" : status, status == null ? "" : status, size, (long) page * size);
        return new Page(List.copyOf(content), page, size, total[0]);
    }

    @Transactional(readOnly = true)
    Reservation detail(long memberId, long reservationId) {
        var rows = jdbc.query("SELECT " + FIELDS + " FROM reservations r JOIN rooms room ON room.id=r.room_id WHERE r.member_id=? AND r.id=?",
                (rs, row) -> map(rs), memberId, reservationId);
        if (rows.isEmpty()) throw new ReservationMissing();
        return rows.getFirst();
    }

    private static Reservation map(ResultSet rs) throws SQLException {
        var cancelledAt = rs.getObject("cancelled_at", OffsetDateTime.class);
        var cancelledBy = rs.getObject("cancelled_by", Long.class);
        return new Reservation(Long.toString(rs.getLong("id")), Long.toString(rs.getLong("member_id")),
                Long.toString(rs.getLong("room_id")), rs.getString("room_name"),
                rs.getObject("start_at", OffsetDateTime.class).toInstant(), rs.getObject("end_at", OffsetDateTime.class).toInstant(),
                rs.getObject("original_end_at", OffsetDateTime.class).toInstant(), rs.getInt("attendee_count"), rs.getString("status"), rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant(), cancelledAt == null ? null : cancelledAt.toInstant(),
                cancelledBy == null ? null : cancelledBy.toString());
    }
    record Page(List<Reservation> content, int page, int size, long totalElements) {}
    record Reservation(String id, String memberId, String roomId, String roomName, Instant startAt, Instant endAt, Instant originalEndAt,
                       int attendeeCount, String status, Instant createdAt, Instant updatedAt, Instant cancelledAt, String cancelledBy) {}
}
final class ReservationMissing extends RuntimeException {}
