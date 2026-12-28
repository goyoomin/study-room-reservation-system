package com.studyroom.reservation.extend;

import org.springframework.http.HttpStatus;

/** HTTP 경계에서 안전한 공개 코드/메시지로 변환하는 도메인 실패. */
public final class ExtensionFailure extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    public ExtensionFailure(HttpStatus status, String code, String message) {
        super(message); this.status=status; this.code=code;
    }
    public HttpStatus status() { return status; }
    public String code() { return code; }
    static ExtensionFailure invalid() { return new ExtensionFailure(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR","예약 연장 입력 형식을 확인해 주세요."); }
    static ExtensionFailure missing() { return new ExtensionFailure(HttpStatus.NOT_FOUND,"RESERVATION_NOT_FOUND","예약을 찾을 수 없습니다."); }
    static ExtensionFailure unavailable() { return new ExtensionFailure(HttpStatus.CONFLICT,"RESERVATION_EXTENSION_UNAVAILABLE","현재 상태에서는 예약을 연장할 수 없습니다."); }
    static ExtensionFailure conflict(String code) { return new ExtensionFailure(HttpStatus.CONFLICT,code,"연장할 시간에 겹치는 예약 또는 운영 제한이 있습니다."); }
}
