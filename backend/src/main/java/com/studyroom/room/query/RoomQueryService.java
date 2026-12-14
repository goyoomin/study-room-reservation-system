package com.studyroom.room.query;

import com.studyroom.common.config.BookingPolicy;
import com.studyroom.room.Room;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class RoomQueryService {
    private final RoomQueryRepository rooms;
    private final BookingPolicy bookingPolicy;
    private final Clock clock;
    private final JdbcTemplate jdbc;

    RoomQueryService(RoomQueryRepository rooms, BookingPolicy bookingPolicy, Clock clock, JdbcTemplate jdbc) {
        this.rooms = rooms;
        this.bookingPolicy = bookingPolicy;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    RoomPage list(int page, int size) {
        long offset = (long) page * size;
        // JPA의 페이지 오프셋은 int로 제한된다. 큰 페이지는 PostgreSQL의 bigint OFFSET을 사용한다.
        if (offset > Integer.MAX_VALUE) {
            long total = rooms.countByStatus(Room.Status.ACTIVE);
            if (offset >= total) return new RoomPage(List.of(), page, size, total);
            var content = jdbc.query("""
                    select id, name, location, capacity, description, status, created_at, updated_at
                    from rooms where status = 'ACTIVE' order by id limit ? offset ?
                    """, (row, rowNum) -> new RoomResponse(Long.toString(row.getLong("id")),
                    row.getString("name"), row.getString("location"), row.getInt("capacity"),
                    row.getString("description"), Room.Status.valueOf(row.getString("status")),
                    row.getObject("created_at", OffsetDateTime.class).toInstant(),
                    row.getObject("updated_at", OffsetDateTime.class).toInstant()), size, offset);
            return new RoomPage(content, page, size, total);
        }
        var result = rooms.findVisible(Room.Status.ACTIVE, PageRequest.of(page, size, Sort.by("id")));
        return new RoomPage(result.getContent().stream().map(RoomResponse::from).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements());
    }

    RoomDetail detail(long id) {
        var room = rooms.findVisibleById(id, Room.Status.ACTIVE).orElseThrow(RoomNotFound::new);
        return RoomDetail.from(room, bookingPolicy, Instant.now(clock));
    }

    record RoomPage(List<RoomResponse> content, int page, int size, long totalElements) {}
    record RoomResponse(String id, String name, String location, int capacity, String description,
                        Room.Status status, Instant createdAt, Instant updatedAt) {
        static RoomResponse from(RoomRow row) {
            return new RoomResponse(row.id().toString(), row.name(), row.location(), row.capacity(),
                    row.description(), row.status(), row.createdAt(), row.updatedAt());
        }
    }
    record RoomDetail(String id, String name, String location, int capacity, String description,
                      Room.Status status, Instant createdAt, Instant updatedAt,
                      BookingPolicy bookingPolicy, Instant serverNow) {
        static RoomDetail from(RoomRow row, BookingPolicy policy, Instant now) {
            return new RoomDetail(row.id().toString(), row.name(), row.location(), row.capacity(),
                    row.description(), row.status(), row.createdAt(), row.updatedAt(), policy, now);
        }
    }
}
