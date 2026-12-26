package com.studyroom.room.admin;

/** 종료되지 않은 활성 예약의 인원을 침해하는 정원 축소. */
final class RoomCapacityConflict extends RuntimeException {
    RoomCapacityConflict() { super("기존 예약 인원보다 정원을 줄일 수 없습니다."); }
}
