package com.studyroom.room.locking;

public class RoomLockNotFound extends RuntimeException {
    public RoomLockNotFound() {
        super("스터디룸을 찾을 수 없습니다.");
    }
}
