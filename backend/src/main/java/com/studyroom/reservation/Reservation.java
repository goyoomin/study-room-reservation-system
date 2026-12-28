package com.studyroom.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "reservations")
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Column(name = "original_end_at", nullable = true)
    private Instant originalEndAt;

    @Column(name = "attendee_count", nullable = false)
    private int attendeeCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;

    @Column(name = "cancelled_at", nullable = true)
    private Instant cancelledAt;

    @Column(name = "cancelled_by", nullable = true)
    private Long cancelledBy;

    protected Reservation() {}

    public static Reservation book(long memberId, long roomId, Instant startAt, Instant endAt,
            int attendeeCount, Instant now) {
        var reservation = new Reservation();
        reservation.memberId = memberId;
        reservation.roomId = roomId;
        reservation.startAt = startAt;
        reservation.endAt = endAt;
        reservation.attendeeCount = attendeeCount;
        reservation.status = Status.ACTIVE;
        reservation.createdAt = now;
        reservation.updatedAt = now;
        return reservation;
    }

    public Long getId() { return id; }
    public Long getMemberId() { return memberId; }
    public Long getRoomId() { return roomId; }
    public Instant getStartAt() { return startAt; }
    public Instant getEndAt() { return endAt; }
    public Instant getOriginalEndAt() { return originalEndAt == null ? endAt : originalEndAt; }
    public int getAttendeeCount() { return attendeeCount; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public Long getCancelledBy() { return cancelledBy; }

    public enum Status { ACTIVE, CANCELLED }
}
