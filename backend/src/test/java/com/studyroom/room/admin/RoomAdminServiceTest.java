package com.studyroom.room.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.studyroom.room.locking.RoomWriteLock;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers
@Import(RoomAdminServiceTest.TestClock.class)
class RoomAdminServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-05T01:00:00Z");
    private static final java.util.concurrent.atomic.AtomicReference<Instant> TIME = new java.util.concurrent.atomic.AtomicReference<>(NOW);
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", DB::getJdbcUrl);
        properties.add("spring.datasource.username", DB::getUsername);
        properties.add("spring.datasource.password", DB::getPassword);
    }
    @TestConfiguration static class TestClock {
        @Bean @Primary Clock testClock() {
            return new Clock() {
                @Override public ZoneId getZone() { return ZoneOffset.UTC; }
                @Override public Clock withZone(ZoneId zone) { return Clock.fixed(TIME.get(), zone); }
                @Override public Instant instant() { return TIME.get(); }
            };
        }
    }
    @Autowired RoomAdminService service;
    @Autowired RoomWriteLock roomLock;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    long admin;

    @BeforeEach void setup() {
        TIME.set(NOW);
        jdbc.execute("TRUNCATE audit_logs,reservations,closures,rooms,members RESTART IDENTITY CASCADE");
        admin = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES ('admin@example.test','test','관리자','ADMIN') RETURNING id", Long.class);
    }

    @Test void createsAndListsActiveAndInactiveRoomsWithAudit() {
        var first = service.create(admin, request("스터디 A", 6, "ACTIVE"));
        var second = service.create(admin, request("스터디 B", 4, "INACTIVE"));
        assertThat(service.list(0, 1).content()).extracting(RoomAdminService.RoomData::id).containsExactly(first.id());
        var page = service.list(1, 1);
        assertThat(page.content()).extracting(RoomAdminService.RoomData::id).containsExactly(second.id());
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE actor_id=? AND resource_type='ROOM'", Long.class, admin)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT changes::text FROM audit_logs WHERE resource_id=?", String.class, first.id()))
                .contains("changedFields").doesNotContain("스터디 A", "원래 설명");
    }

    @Test void changesOnlySuppliedFieldsAndExplicitNullClearsDescription() {
        var created = service.create(admin, request("원래 이름", 6, "ACTIVE"));
        var renamed = service.patch(admin, created.id(), Map.of("name", "\u3000새 이름\u00a0"));
        assertThat(renamed.name()).isEqualTo("새 이름");
        assertThat(renamed.description()).isEqualTo("원래 설명");
        var clear = new HashMap<String, Object>(); clear.put("description", null);
        assertThat(service.patch(admin, created.id(), clear).description()).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_id=?", Long.class, created.id())).isEqualTo(3);
    }

    @Test void loweringCapacityChecksUnfinishedActiveReservationsAtServerNow() {
        var room = service.create(admin, request("정원 검사", 10, "ACTIVE"));
        reservation(room.id(), NOW.minusSeconds(1800), NOW.plusSeconds(1800), 7, false);
        assertThatThrownBy(() -> service.patch(admin, room.id(), Map.of("capacity", 6)))
                .isInstanceOf(RoomCapacityConflict.class);
        assertThat(service.patch(admin, room.id(), Map.of("capacity", 7)).capacity()).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_id=?", Long.class, room.id())).isEqualTo(2);
    }

    @Test void endedOrCancelledReservationsDoNotPreventReduction() {
        var room = service.create(admin, request("지난 예약", 10, "ACTIVE"));
        reservation(room.id(), NOW.minusSeconds(3600), NOW, 9, false);
        reservation(room.id(), NOW.plusSeconds(1800), NOW.plusSeconds(3600), 8, true);
        assertThat(service.patch(admin, room.id(), Map.of("capacity", 1)).capacity()).isEqualTo(1);
    }

    @Test void stateChangesPreserveReservationsAndRepeatedStateIsIdempotent() {
        var room = service.create(admin, request("상태 검사", 5, "ACTIVE"));
        reservation(room.id(), NOW.plusSeconds(1800), NOW.plusSeconds(3600), 3, false);
        jdbc.update("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES (?,?,?,?,?,?)",
                room.id(), admin, NOW.plusSeconds(7200).atOffset(ZoneOffset.UTC),
                NOW.plusSeconds(9000).atOffset(ZoneOffset.UTC), "점검", "ACTIVE");
        assertThat(service.changeStatus(admin, room.id(), Map.of("status", "INACTIVE")).status()).isEqualTo("INACTIVE");
        assertThat(service.changeStatus(admin, room.id(), Map.of("status", "INACTIVE")).status()).isEqualTo("INACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE room_id=? AND status='ACTIVE'", Long.class, room.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM closures WHERE room_id=? AND status='ACTIVE'", Long.class, room.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_id=?", Long.class, room.id())).isEqualTo(2);
        assertThat(service.changeStatus(admin, room.id(), Map.of("status", "ACTIVE")).status()).isEqualTo("ACTIVE");
    }

    @Test void duplicateNameIncludingInactiveRoomRollsBackWithoutAudit() {
        service.create(admin, request("Study Room", 5, "INACTIVE"));
        assertThatThrownBy(() -> service.create(admin, request("\u3000study room\u00a0", 5, "ACTIVE")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isEqualTo(1);
    }

    @Test void duplicateRenameKeepsTheExistingRoomAndAuditUnchanged() {
        service.create(admin, request("기존 이름", 5, "INACTIVE"));
        var other = service.create(admin, request("다른 이름", 5, "ACTIVE"));
        assertThatThrownBy(() -> service.patch(admin, other.id(), Map.of("name", "\u3000기존 이름\u00a0")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT name FROM rooms WHERE id=?", String.class, other.id())).isEqualTo("다른 이름");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isEqualTo(2);
    }

    @Test void concurrentDuplicateNamesCreateOnlyOneRoom() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            java.util.concurrent.Callable<Boolean> create = () -> {
                if (!start.await(8, TimeUnit.SECONDS)) throw new IllegalStateException("대기 시간 초과");
                try { service.create(admin, request("경합 이름", 5, "ACTIVE")); return true; }
                catch (DataIntegrityViolationException error) { return false; }
            };
            var first = executor.submit(create);
            var second = executor.submit(create);
            start.countDown();
            assertThat(java.util.List.of(first.get(8, TimeUnit.SECONDS), second.get(8, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isEqualTo(1);
        }
    }

    @Test void auditFailureRollsBackTheRoomChange() {
        var room = service.create(admin, request("롤백 검사", 5, "ACTIVE"));
        assertThatThrownBy(() -> service.patch(999999, room.id(), Map.of("capacity", 3)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> service.changeStatus(999999, room.id(), Map.of("status", "INACTIVE")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> service.create(999999, request("생성 롤백", 5, "ACTIVE")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT capacity FROM rooms WHERE id=?", Integer.class, room.id())).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT status FROM rooms WHERE id=?", String.class, room.id())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_id=?", Long.class, room.id())).isEqualTo(1);
    }

    @Test void lockSerializesCapacityReductionBehindReservationWrite() throws Exception {
        var room = service.create(admin, request("경합 검사", 10, "ACTIVE"));
        try (var executor = Executors.newFixedThreadPool(2)) {
            var inserted = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var holder = executor.submit(() -> new TransactionTemplate(transactions).execute(status -> {
                roomLock.lock(room.id());
                reservation(room.id(), NOW.plusSeconds(1800), NOW.plusSeconds(3600), 8, false);
                inserted.countDown();
                try { if (!release.await(8, TimeUnit.SECONDS)) throw new IllegalStateException("대기 시간 초과"); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
                return null;
            }));
            try {
                assertThat(inserted.await(8, TimeUnit.SECONDS)).isTrue();
                var reducer = executor.submit(() -> org.assertj.core.api.Assertions.catchThrowable(
                        () -> service.patch(admin, room.id(), Map.of("capacity", 5))));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                boolean blocked = false;
                while (System.nanoTime() < deadline && !blocked) {
                    blocked = Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE cardinality(pg_blocking_pids(pid)) > 0)", Boolean.class));
                    if (!blocked) Thread.sleep(10);
                }
                assertThat(blocked).isTrue();
                release.countDown();
                holder.get(8, TimeUnit.SECONDS);
                assertThat(reducer.get(8, TimeUnit.SECONDS)).isInstanceOf(RoomCapacityConflict.class);
                assertThat(jdbc.queryForObject("SELECT capacity FROM rooms WHERE id=?", Integer.class, room.id())).isEqualTo(10);
            } finally { release.countDown(); }
        }
    }

    @Test void capacityCheckUsesTimeAfterWaitingForRoomLock() throws Exception {
        var room = service.create(admin, request("시각 경계 검사", 10, "ACTIVE"));
        reservation(room.id(), NOW.minusSeconds(1800), NOW.plusSeconds(1), 8, false);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var locked = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var holder = executor.submit(() -> new TransactionTemplate(transactions).execute(status -> {
                roomLock.lock(room.id());
                locked.countDown();
                try { if (!release.await(8, TimeUnit.SECONDS)) throw new IllegalStateException("대기 시간 초과"); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
                return null;
            }));
            try {
                assertThat(locked.await(8, TimeUnit.SECONDS)).isTrue();
                var reducer = executor.submit(() -> service.patch(admin, room.id(), Map.of("capacity", 5)));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                boolean blocked = false;
                while (System.nanoTime() < deadline && !blocked) {
                    blocked = Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE cardinality(pg_blocking_pids(pid)) > 0)", Boolean.class));
                    if (!blocked) Thread.sleep(10);
                }
                assertThat(blocked).isTrue();
                TIME.set(NOW.plusSeconds(2));
                release.countDown();
                holder.get(8, TimeUnit.SECONDS);
                assertThat(reducer.get(8, TimeUnit.SECONDS).capacity()).isEqualTo(5);
                assertThat(jdbc.queryForObject("SELECT capacity FROM rooms WHERE id=?", Integer.class, room.id())).isEqualTo(5);
            } finally { release.countDown(); }
        }
    }

    private Map<String, Object> request(String name, int capacity, String status) {
        return Map.of("name", name, "location", "1층", "capacity", capacity, "status", status, "description", "원래 설명");
    }
    private void reservation(long room, Instant start, Instant end, int count, boolean cancelled) {
        jdbc.update("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status,cancelled_at,cancelled_by) VALUES (?,?,?,?,?,?,?,?)",
                admin, room, start.atOffset(ZoneOffset.UTC), end.atOffset(ZoneOffset.UTC), count,
                cancelled ? "CANCELLED" : "ACTIVE", cancelled ? NOW.minusSeconds(1).atOffset(ZoneOffset.UTC) : null, cancelled ? admin : null);
    }
}
