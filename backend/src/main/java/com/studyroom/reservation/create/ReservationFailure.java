package com.studyroom.reservation.create;

import org.springframework.http.HttpStatus;

final class ReservationFailure extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    ReservationFailure(HttpStatus status, String code, String message) {
        super(message); this.status = status; this.code = code;
    }
    HttpStatus status() { return status; }
    String code() { return code; }
    static ReservationFailure invalid() {
        return new ReservationFailure(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "예약 입력값과 형식을 확인해 주세요.");
    }
    static ReservationFailure conflict(String code, String message) {
        return new ReservationFailure(HttpStatus.CONFLICT, code, message);
    }
}
