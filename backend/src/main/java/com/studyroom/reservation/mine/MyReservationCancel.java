package com.studyroom.reservation.mine;

import com.studyroom.reservation.cancel.CancellationPolicy;
import com.studyroom.room.locking.RoomWriteLock;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 본인 확인 → 룸 잠금 → 최신 예약·서버 시각 확인 → 상태 변경. */
@Service
class MyReservationCancel {
    private final JdbcTemplate jdbc;
    private final RoomWriteLock roomLock;
    private final Clock clock;
    private final CancellationPolicy policy = new CancellationPolicy();
    MyReservationCancel(JdbcTemplate jdbc, RoomWriteLock roomLock, Clock clock) {
        this.jdbc=jdbc; this.roomLock=roomLock; this.clock=clock;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void cancel(long memberId, long reservationId) {
        var rooms = jdbc.query("SELECT room_id FROM reservations WHERE id=? AND member_id=?",
                (rs,row) -> rs.getLong(1), reservationId, memberId);
        if (rooms.isEmpty()) throw new ReservationMissing();
        roomLock.lock(rooms.getFirst());
        var entries = jdbc.query("SELECT status,start_at FROM reservations WHERE id=? AND member_id=? AND room_id=?",
                (rs,row) -> new Current(rs.getString("status"),rs.getObject("start_at",OffsetDateTime.class)),
                reservationId,memberId,rooms.getFirst());
        if (entries.isEmpty()) throw new ReservationMissing();
        var current=entries.getFirst();
        var now=clock.instant();
        switch (policy.decide(current.status().equals("CANCELLED"),current.start().toInstant(),now)) {
            case ALREADY_CANCELLED -> { return; }
            case ALREADY_STARTED -> throw new ReservationAlreadyStarted();
            case CANCEL -> {
                int count=jdbc.update("UPDATE reservations SET status='CANCELLED',cancelled_at=?,cancelled_by=?,updated_at=? WHERE id=? AND member_id=? AND status='ACTIVE'",
                        now.atOffset(ZoneOffset.UTC),memberId,now.atOffset(ZoneOffset.UTC),reservationId,memberId);
                if (count != 1) throw new IllegalStateException("예약 상태가 변경되었습니다.");
            }
        }
    }
    private record Current(String status, OffsetDateTime start) {}
}
final class ReservationAlreadyStarted extends RuntimeException {}
