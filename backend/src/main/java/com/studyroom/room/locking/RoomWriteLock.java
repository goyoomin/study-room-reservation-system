package com.studyroom.room.locking;

import com.studyroom.room.Room;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 룸 관련 쓰기의 첫 단계. 호출자의 쓰기 트랜잭션이 끝날 때까지 잠금을 유지한다. */
@Repository
public class RoomWriteLock {
    @PersistenceContext private EntityManager entities;
    private final JdbcTemplate jdbc;
    private final int timeoutMs;

    public RoomWriteLock(JdbcTemplate jdbc,
            @Value("${studyroom.room-lock.timeout-ms:3000}") int timeoutMs) {
        if (timeoutMs < 1) throw new IllegalArgumentException("룸 잠금 대기 시간은 양수여야 합니다.");
        this.jdbc = jdbc;
        this.timeoutMs = timeoutMs;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public LockedRoom lock(long roomId) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("룸 쓰기 잠금에는 쓰기 트랜잭션이 필요합니다.");
        }
        // 풀 연결 전체가 아닌 현재 트랜잭션에 적용하고, 기존의 더 짧은 제한은 보존한다.
        jdbc.queryForObject("""
                SELECT set_config('lock_timeout',
                    (CASE WHEN setting::int = 0 THEN ?
                          ELSE least(setting::int, ?) END)::text || 'ms', true)
                FROM pg_settings WHERE name = 'lock_timeout'
                """, String.class, timeoutMs, timeoutMs);
        Room room = entities.find(Room.class, roomId, LockModeType.PESSIMISTIC_WRITE);
        if (room == null) throw new RoomLockNotFound();
        // find의 잠금 승격은 이미 관리 중인 Entity의 오래된 필드를 갱신하지 않는다.
        // 호출자는 이 진입점보다 먼저 Room을 수정하면 안 된다.
        entities.refresh(room, LockModeType.PESSIMISTIC_WRITE);
        return new LockedRoom(room.getId(), room.getStatus(), room.getCapacity());
    }

    public record LockedRoom(long id, Room.Status status, int capacity) {}
}
