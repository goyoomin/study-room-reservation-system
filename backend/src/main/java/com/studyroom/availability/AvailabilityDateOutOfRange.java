package com.studyroom.availability;

/** API 연결 단계에서 400 INVALID_RESERVATION_TIME으로 매핑할 도메인 오류. */
public final class AvailabilityDateOutOfRange extends IllegalArgumentException {
    public AvailabilityDateOutOfRange() { super("예약 가능 기간 안의 날짜를 선택해 주세요."); }
}
