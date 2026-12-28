package com.studyroom.reservation.extend;

/** 입력 시각·DB 내부 정보를 포함하지 않는 도메인 오류. HTTP 매핑은 API 연결 단계에서 정한다. */
public final class InvalidReservationExtension extends RuntimeException {
    public InvalidReservationExtension() {
        super("예약 연장 시간이 이용 규칙을 충족하지 않습니다.");
    }
}
