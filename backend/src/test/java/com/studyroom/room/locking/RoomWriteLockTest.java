package com.studyroom.room.locking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.studyroom.room.Room;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=4")
@Testcontainers
class RoomWriteLockTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired RoomWriteLock locks;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired DataSource dataSource;
    @PersistenceContext EntityManager entities;

    @BeforeEach
    void rooms() {
        jdbc.execute("TRUNCATE audit_logs,reservations,closures,rooms,members RESTART IDENTITY CASCADE");
        jdbc.update("INSERT INTO rooms(name,location,capacity,status) VALUES ('잠금룸1','1층',4,'ACTIVE'),('잠금룸2','2층',4,'ACTIVE')");
    }

    @Test
    void requiresAnExistingTransactionInsteadOfReleasingBeforeCallerWrites() {
        assertThatThrownBy(() -> locks.lock(1)).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void rejectsReadOnlyTransactions() {
        var transaction = new TransactionTemplate(transactions);
        transaction.setReadOnly(true);
        assertThatThrownBy(() -> transaction.execute(status -> locks.lock(1)))
                .isInstanceOf(InvalidDataAccessApiUsageException.class)
                .hasRootCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void returnsCurrentStateWithoutPreventingInactiveRoomMaintenance() {
        jdbc.update("UPDATE rooms SET status='INACTIVE',capacity=7 WHERE id=1");
        assertThat(inTransaction(() -> locks.lock(1)))
                .isEqualTo(new RoomWriteLock.LockedRoom(1, Room.Status.INACTIVE, 7));
    }

    @Test
    void distinguishesAMissingRoomFromDatabaseFailures() {
        assertThatThrownBy(() -> inTransaction(() -> locks.lock(999)))
                .isInstanceOf(RoomLockNotFound.class);
    }

    @Test
    void holdsSameRoomUntilCallerCommitAndRereadsCommittedState() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var held = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var waiterReady = new CountDownLatch(1);
            var waiterPid = new java.util.concurrent.atomic.AtomicInteger();
            Future<?> holder = executor.submit(() -> inTransaction(() -> {
                locks.lock(1);
                jdbc.update("UPDATE rooms SET status='INACTIVE',capacity=2 WHERE id=1");
                held.countDown();
                await(release);
                return null;
            }));
            try {
                await(held);
                Future<RoomWriteLock.LockedRoom> waiter = executor.submit(() -> inTransaction(() -> {
                    waiterPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    waiterReady.countDown();
                    return locks.lock(1);
                }));
                await(waiterReady);
                awaitDatabaseBlock(waiterPid.get());
                assertThat(waiter.isDone()).isFalse();
                release.countDown();
                holder.get(8, TimeUnit.SECONDS);
                assertThat(waiter.get(8, TimeUnit.SECONDS))
                        .isEqualTo(new RoomWriteLock.LockedRoom(1, Room.Status.INACTIVE, 2));
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void allowsAnotherRoomWhileTheFirstRoomIsLocked() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var held = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            Future<?> holder = executor.submit(() -> inTransaction(() -> {
                locks.lock(1);
                held.countDown();
                await(release);
                return null;
            }));
            try {
                await(held);
                var other = executor.submit(() -> inTransaction(() -> locks.lock(2)));
                assertThat(other.get(2, TimeUnit.SECONDS).id()).isEqualTo(2);
                assertThat(holder.isDone()).isFalse();
            } finally {
                release.countDown();
                holder.get(8, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void rollsBackCallerWritesAndReleasesTheLock() {
        assertThatThrownBy(() -> inTransaction(() -> {
            locks.lock(1);
            jdbc.update("UPDATE rooms SET capacity=2 WHERE id=1");
            throw new IllegalArgumentException("의도적인 롤백");
        })).isInstanceOf(IllegalArgumentException.class);
        assertThat(inTransaction(() -> locks.lock(1)).capacity()).isEqualTo(4);
    }

    @Test
    void refreshesAnEntityPreviouslyReadByTheCaller() {
        inTransaction(() -> {
            Room cached = entities.find(Room.class, 1L);
            assertThat(cached.getCapacity()).isEqualTo(4);
            var separate = new TransactionTemplate(transactions);
            separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            separate.execute(status -> {
                locks.lock(1);
                jdbc.update("UPDATE rooms SET capacity=9 WHERE id=1");
                return null;
            });
            assertThat(cached.getCapacity()).isEqualTo(4);
            assertThat(locks.lock(1).capacity()).isEqualTo(9);
            return null;
        });
    }

    @Test
    void propagatesLockTimeoutInsteadOfReportingAReservationConflict() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var held = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            Future<?> holder = executor.submit(() -> inTransaction(() -> {
                locks.lock(1);
                held.countDown();
                await(release);
                return null;
            }));
            try {
                await(held);
                var failure = executor.submit(() -> catchThrowable(() -> inTransaction(() -> locks.lock(1))));
                assertThat(sqlState(failure.get(8, TimeUnit.SECONDS))).isEqualTo("55P03");
            } finally {
                release.countDown();
                holder.get(8, TimeUnit.SECONDS);
            }
            assertThat(inTransaction(() -> locks.lock(1)).capacity()).isEqualTo(4);
        }
    }

    @Test
    void propagatesDeadlockAndRollsBackOnlyTheVictimTransaction() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstLocks = new CountDownLatch(2);
            Future<Throwable> first = executor.submit(() -> oppositeLocks(1, 2, 5, firstLocks));
            Future<Throwable> second = executor.submit(() -> oppositeLocks(2, 1, 6, firstLocks));
            Throwable a = first.get(8, TimeUnit.SECONDS);
            Throwable b = second.get(8, TimeUnit.SECONDS);
            assertThat((a == null ? 1 : 0) + (b == null ? 1 : 0)).isEqualTo(1);
            assertThat(sqlState(a == null ? b : a)).isEqualTo("40P01");
            assertThat(jdbc.queryForList("SELECT capacity FROM rooms ORDER BY id", Integer.class))
                    .containsExactly(a == null ? 5 : 4, b == null ? 6 : 4);
        }
    }

    @Test
    void preservesAStricterExistingTimeout() {
        inTransaction(() -> {
            jdbc.queryForObject("SELECT set_config('lock_timeout','50ms',true)", String.class);
            locks.lock(1);
            assertThat(timeout()).isEqualTo(50);
            return null;
        });
    }

    @Test
    void restoresThePhysicalConnectionTimeoutAfterCommit() throws Exception {
        assertTimeoutRestored(false);
    }

    @Test
    void restoresThePhysicalConnectionTimeoutAfterRollback() throws Exception {
        assertTimeoutRestored(true);
    }

    private void assertTimeoutRestored(boolean rollback) throws Exception {
        int pid = new TransactionTemplate(transactions).execute(status -> {
            locks.lock(1);
            assertThat(timeout()).isBetween(1, 3000);
            if (rollback) status.setRollbackOnly();
            return jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        });
        List<Connection> connections = new ArrayList<>();
        boolean found = false;
        try {
            for (int i = 0; i < 4; i++) {
                Connection connection = dataSource.getConnection();
                connections.add(connection);
                try (var statement = connection.createStatement();
                        var rows = statement.executeQuery("SELECT pg_backend_pid(),setting::int FROM pg_settings WHERE name='lock_timeout'")) {
                    rows.next();
                    if (rows.getInt(1) == pid) {
                        found = true;
                        assertThat(rows.getInt(2)).isZero();
                    }
                }
            }
            assertThat(found).as("잠금을 사용한 실제 풀 연결을 재확인").isTrue();
        } finally {
            for (Connection connection : connections) connection.close();
        }
    }

    private Throwable oppositeLocks(long first, long second, int capacity, CountDownLatch barrier) {
        return catchThrowable(() -> inTransaction(() -> {
            locks.lock(first);
            jdbc.update("UPDATE rooms SET capacity=? WHERE id=?", capacity, first);
            barrier.countDown();
            await(barrier);
            locks.lock(second);
            return null;
        }));
    }

    private int timeout() {
        return jdbc.queryForObject("SELECT setting::int FROM pg_settings WHERE name='lock_timeout'", Integer.class);
    }

    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactions).execute(status -> action.get());
    }

    private void awaitDatabaseBlock(int pid) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT cardinality(pg_blocking_pids(?)) > 0", Boolean.class, pid))) return;
            Thread.sleep(10);
        }
        throw new AssertionError("같은 룸 요청의 PostgreSQL 잠금 대기가 관찰되지 않음");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new AssertionError("동시 실행 동기화 시간 초과");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }

    private static String sqlState(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof SQLException sql) return sql.getSQLState();
        }
        return null;
    }
}
