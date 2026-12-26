package com.studyroom.room.admin;

/** 운영 룸 입력 오류. HTTP 응답으로 변환할 때 입력 원문을 노출하지 않는다. */
final class RoomAdminInputException extends RuntimeException {
    private final String field;

    RoomAdminInputException(String field) {
        super("룸 입력값을 확인해 주세요.");
        this.field = field;
    }

    String field() { return field; }
}
