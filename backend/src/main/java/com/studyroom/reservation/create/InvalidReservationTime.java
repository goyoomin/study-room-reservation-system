package com.studyroom.reservation.create;

public final class InvalidReservationTime extends RuntimeException {
    public InvalidReservationTime() {
        super("예약 시간은 영업시간, 예약 단위와 예약 가능 기간을 충족해야 합니다.");
    }
}
