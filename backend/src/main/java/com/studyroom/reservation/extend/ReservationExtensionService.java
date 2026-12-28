package com.studyroom.reservation.extend;

import com.studyroom.reservation.ReservationRepository;
import com.studyroom.reservation.ReservationResponse;
import com.studyroom.room.Room;
import com.studyroom.room.locking.RoomWriteLock;
import java.time.*;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class ReservationExtensionService {
    private final JdbcTemplate jdbc;
    private final RoomWriteLock rooms;
    private final ReservationRepository reservations;
    private final ReservationExtensionTimeValidator.Rules rules;
    private final Clock clock;
    private final ObjectMapper mapper;
    private final ReservationExtensionTimeValidator times=new ReservationExtensionTimeValidator();
    ReservationExtensionService(JdbcTemplate jdbc,RoomWriteLock rooms,ReservationRepository reservations,
            ReservationExtensionTimeValidator.Rules rules,Clock clock,ObjectMapper mapper) {
        this.jdbc=jdbc;this.rooms=rooms;this.reservations=reservations;this.rules=rules;this.clock=clock;this.mapper=mapper;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public ReservationResponse extend(long memberId,long reservationId,Instant requestedEnd) {
        var roomIds=jdbc.query("SELECT room_id FROM reservations WHERE id=? AND member_id=?",(rs,n)->rs.getLong(1),reservationId,memberId);
        if(roomIds.isEmpty()) throw ExtensionFailure.missing();
        long roomId=roomIds.getFirst();
        var room=rooms.lock(roomId);
        jdbc.queryForObject("SELECT id FROM members WHERE id=? FOR UPDATE",Long.class,memberId);
        var rows=jdbc.query("SELECT start_at,end_at,original_end_at,status FROM reservations WHERE id=? AND member_id=? AND room_id=?",(rs,n)->{
            var original=rs.getObject("original_end_at",OffsetDateTime.class);
            return new Current(rs.getObject("start_at",OffsetDateTime.class).toInstant(),rs.getObject("end_at",OffsetDateTime.class).toInstant(),original==null?null:original.toInstant(),rs.getString("status"));
        },reservationId,memberId,roomId);
        if(rows.isEmpty()) throw ExtensionFailure.missing();
        var current=rows.getFirst();
        Instant now=clock.instant();
        if(!current.status().equals("ACTIVE")) throw ExtensionFailure.unavailable();
        // 절대 종료가 이미 확정됐으면 새 쓰기/감사 없이 같은 결과를 돌려준다.
        if(current.original()!=null && current.end().equals(requestedEnd)) return response(reservationId,roomId);
        if(room.status()!=Room.Status.ACTIVE) throw new ExtensionFailure(HttpStatus.CONFLICT,"ROOM_INACTIVE","현재 이용할 수 없는 스터디룸입니다.");
        if(Duration.between(now,current.end()).compareTo(Duration.ofMinutes(rules.noticeMinutes()))<0) throw ExtensionFailure.unavailable();
        Instant original=current.original()==null?current.end():current.original();
        times.validate(current.start(),original,current.end(),requestedEnd,now,rules);
        var from=current.end().atOffset(ZoneOffset.UTC);var until=requestedEnd.atOffset(ZoneOffset.UTC);
        if(Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM reservations WHERE room_id=? AND id<>? AND status='ACTIVE' AND start_at<? AND end_at>?)
                    OR EXISTS(SELECT 1 FROM closures WHERE room_id=? AND status='ACTIVE' AND start_at<? AND end_at>?)
                """,Boolean.class,roomId,reservationId,until,from,roomId,until,from))) throw ExtensionFailure.conflict("RESERVATION_CONFLICT");
        if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM reservations WHERE member_id=? AND id<>? AND status='ACTIVE' AND start_at<? AND end_at>?)",Boolean.class,memberId,reservationId,until,from))) throw ExtensionFailure.conflict("MEMBER_RESERVATION_CONFLICT");
        int updated=jdbc.update("""
                UPDATE reservations SET original_end_at=COALESCE(original_end_at,end_at),end_at=?,updated_at=?
                WHERE id=? AND member_id=? AND status='ACTIVE' AND end_at=? AND original_end_at IS NOT DISTINCT FROM ?
                """,until,now.atOffset(ZoneOffset.UTC),reservationId,memberId,from,current.original()==null?null:current.original().atOffset(ZoneOffset.UTC));
        if(updated!=1) throw ExtensionFailure.unavailable();
        String changes=mapper.writeValueAsString(Map.of("originalEndAt",original.toString(),"previousEndAt",current.end().toString(),"endAt",requestedEnd.toString()));
        jdbc.update("INSERT INTO audit_logs(actor_id,actor_type,action,resource_type,resource_id,occurred_at,changes) VALUES (?,'MEMBER','RESERVATION_EXTENDED','RESERVATION',?,?,?::jsonb)",memberId,reservationId,now.atOffset(ZoneOffset.UTC),changes);
        return response(reservationId,roomId);
    }
    private ReservationResponse response(long id,long roomId) {
        var reservation=reservations.findById(id).orElseThrow(ExtensionFailure::missing);
        String name=jdbc.queryForObject("SELECT name FROM rooms WHERE id=?",String.class,roomId);
        return ReservationResponse.from(reservation,name);
    }
    private record Current(Instant start,Instant end,Instant original,String status) {}
}
