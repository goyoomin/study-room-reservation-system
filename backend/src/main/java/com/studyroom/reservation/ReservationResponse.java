package com.studyroom.reservation;

import java.time.Instant;

/** 예약 API 계약. 회원 개인정보와 JPA Entity는 노출하지 않는다. */
public record ReservationResponse(String id, String memberId, String roomId, String roomName,
        Instant startAt, Instant endAt, Instant originalEndAt, int attendeeCount, Reservation.Status status,
        Instant createdAt, Instant updatedAt, Instant cancelledAt, String cancelledBy) {
    public static ReservationResponse from(Reservation reservation, String roomName) {
        return new ReservationResponse(reservation.getId().toString(), reservation.getMemberId().toString(),
                reservation.getRoomId().toString(), roomName, reservation.getStartAt(), reservation.getEndAt(),
                reservation.getOriginalEndAt(), reservation.getAttendeeCount(), reservation.getStatus(), reservation.getCreatedAt(),
                reservation.getUpdatedAt(), reservation.getCancelledAt(),
                reservation.getCancelledBy() == null ? null : reservation.getCancelledBy().toString());
    }
}
