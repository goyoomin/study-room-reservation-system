package com.studyroom.availability;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 가용성 계산에 필요한 시간 범위만 조회한다. 예약 생성의 잠금·중복 검증을 대신하지 않는다. */
@Repository
public class AvailabilityQueryRepository {
    private static final String RESERVATIONS = """
            SELECT start_at, end_at FROM reservations
            WHERE room_id = ? AND status = 'ACTIVE' AND start_at < ? AND end_at > ?
            ORDER BY start_at, end_at
            """;
    private static final String CLOSURES = """
            SELECT start_at, end_at FROM closures
            WHERE room_id = ? AND status = 'ACTIVE' AND start_at < ? AND end_at > ?
            ORDER BY start_at, end_at
            """;
    private final JdbcTemplate jdbc;

    public AvailabilityQueryRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public Optional<Snapshot> findActiveRoomOccupancy(long roomId, TimeRange window) {
        Objects.requireNonNull(window, "window");
        boolean visible = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM rooms WHERE id = ? AND status = 'ACTIVE')", Boolean.class, roomId));
        if (!visible) return Optional.empty();
        return Optional.of(new Snapshot(ranges(RESERVATIONS, roomId, window), ranges(CLOSURES, roomId, window)));
    }

    private List<TimeRange> ranges(String sql, long roomId, TimeRange window) {
        // 저장값은 마이크로초 격자에 있다. 입력을 드라이버가 반올림해 실제 교집합을 놓치지 않도록 한다.
        var lower = window.startAt().truncatedTo(ChronoUnit.MICROS);
        var upper = window.endAt().truncatedTo(ChronoUnit.MICROS);
        if (upper.isBefore(window.endAt())) upper = upper.plus(1, ChronoUnit.MICROS);
        return jdbc.query(sql, (row, number) -> new TimeRange(
                        row.getObject("start_at", OffsetDateTime.class).toInstant(),
                        row.getObject("end_at", OffsetDateTime.class).toInstant()),
                roomId, upper.atOffset(ZoneOffset.UTC), lower.atOffset(ZoneOffset.UTC));
    }

    /** 내부 조회 결과다. 공개 API는 이 점유 목록 대신 계산된 가용 슬롯을 응답한다. */
    public record Snapshot(List<TimeRange> reservations, List<TimeRange> closures) {
        public Snapshot {
            reservations = List.copyOf(reservations);
            closures = List.copyOf(closures);
        }
    }
}
