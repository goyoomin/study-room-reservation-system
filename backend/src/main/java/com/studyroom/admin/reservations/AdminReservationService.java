package com.studyroom.admin.reservations;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AdminReservationService {
    private final JdbcTemplate jdbc;
    AdminReservationService(JdbcTemplate jdbc) {this.jdbc=jdbc;}

    // 단일 문장의 count와 page가 같은 READ COMMITTED snapshot을 사용한다.
    @Transactional(readOnly=true)
    ReservationPage list(AdminReservationQuery q) {
        String predicate="r.start_at < ? AND r.end_at > ?";
        var args=new ArrayList<Object>();args.add(q.until().atOffset(ZoneOffset.UTC));args.add(q.from().atOffset(ZoneOffset.UTC));
        if(q.roomId()!=null){predicate+=" AND r.room_id = ?";args.add(q.roomId());}
        if(q.status()!=null){predicate+=" AND r.status = ?";args.add(q.status());}
        String sql="""
            WITH filtered AS NOT MATERIALIZED (
              SELECT r.id,r.member_id,r.room_id,room.name AS room_name,m.name AS member_name,
                     r.start_at,r.end_at,r.attendee_count,r.status,r.created_at,r.updated_at,r.cancelled_at,r.cancelled_by
              FROM reservations r JOIN rooms room ON room.id=r.room_id JOIN members m ON m.id=r.member_id
              WHERE %s
            )
            SELECT page.*, totals.total_elements FROM (SELECT count(*) AS total_elements FROM filtered) totals
            LEFT JOIN LATERAL (SELECT * FROM filtered ORDER BY %s LIMIT ? OFFSET ?) page ON true
            """.formatted(predicate,q.order());
        args.add(q.size());args.add((long)q.page()*q.size());
        return jdbc.query(sql,rs->{
            var content=new ArrayList<ReservationRow>();long total=0;
            while(rs.next()) {
                total=rs.getLong("total_elements");
                if(rs.getObject("id")==null)continue;
                content.add(new ReservationRow(rs.getString("id"),rs.getString("member_id"),rs.getString("room_id"),rs.getString("room_name"),rs.getString("member_name"),
                    time(rs,"start_at"),time(rs,"end_at"),rs.getInt("attendee_count"),rs.getString("status"),time(rs,"created_at"),time(rs,"updated_at"),time(rs,"cancelled_at"),rs.getString("cancelled_by")));
            }
            return new ReservationPage(List.copyOf(content),q.page(),q.size(),total);
        },args.toArray());
    }
    private static Instant time(java.sql.ResultSet rs,String column) throws java.sql.SQLException {
        var value=rs.getObject(column,OffsetDateTime.class);return value==null?null:value.toInstant();
    }
    record ReservationPage(List<ReservationRow> content,int page,int size,long totalElements) {}
    record ReservationRow(String id,String memberId,String roomId,String roomName,String memberName,
        Instant startAt,Instant endAt,int attendeeCount,String status,Instant createdAt,Instant updatedAt,Instant cancelledAt,String cancelledBy) {}
}
