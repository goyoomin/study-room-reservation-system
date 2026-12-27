package com.studyroom.reservation.create;

import com.studyroom.common.config.BookingPolicy;
import com.studyroom.reservation.*;
import com.studyroom.room.Room;
import com.studyroom.room.locking.RoomWriteLock;
import java.time.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationCreateService {
    private final RoomWriteLock rooms;
    private final ReservationConflictRepository conflicts;
    private final ReservationRepository reservations;
    private final Clock clock;
    private final ReservationTimeValidator times = new ReservationTimeValidator();
    private final ReservationTimeValidator.Rules rules;
    ReservationCreateService(RoomWriteLock rooms, ReservationConflictRepository conflicts,
            ReservationRepository reservations, BookingPolicy policy, Clock clock) {
        this.rooms = rooms; this.conflicts = conflicts; this.reservations = reservations; this.clock = clock;
        rules = new ReservationTimeValidator.Rules(ZoneId.of(policy.timezone()), LocalTime.parse(policy.businessOpen()),
                LocalTime.parse(policy.businessClose()), policy.slotMinutes(), policy.minReservationMinutes(),
                policy.maxReservationMinutes(), policy.bookingWindowDays());
    }
    @Transactional
    public ReservationResponse create(long memberId, ReservationInput input) {
        var room = rooms.lock(input.roomId());
        // 같은 회원의 다른 룸 예약도 직렬화한다. 항상 룸→회원 순서다.
        conflicts.lockMember(memberId);
        Instant now = clock.instant();
        times.validate(input.startAt(), input.endAt(), now, rules);
        if (room.status() != Room.Status.ACTIVE) throw ReservationFailure.conflict("ROOM_INACTIVE", "현재 이용할 수 없는 스터디룸입니다.");
        if (input.attendeeCount() > room.capacity()) throw ReservationFailure.conflict("ROOM_CAPACITY_EXCEEDED", "스터디룸의 최대 인원을 초과했습니다.");
        if (conflicts.roomOverlaps(input.roomId(), input.startAt(), input.endAt()))
            throw ReservationFailure.conflict("RESERVATION_CONFLICT", "선택한 시간은 더 이상 예약할 수 없습니다.");
        if (conflicts.memberOverlaps(memberId, input.startAt(), input.endAt()))
            throw ReservationFailure.conflict("MEMBER_RESERVATION_CONFLICT", "같은 시간에 본인의 다른 예약이 있습니다.");
        var reservation = reservations.saveAndFlush(Reservation.book(memberId, input.roomId(), input.startAt(),
                input.endAt(), input.attendeeCount(), now));
        return ReservationResponse.from(reservation, conflicts.roomName(input.roomId()));
    }
}
