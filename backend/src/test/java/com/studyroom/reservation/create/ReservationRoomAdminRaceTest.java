package com.studyroom.reservation.create;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** CC05/CC06: 실제 두 HTTP 쓰기 요청의 룸 잠금과 최종 상태를 양방향으로 검증한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "studyroom.room-lock.timeout-ms=15000")
@Testcontainers
@Import(ReservationRoomAdminRaceTest.TimeConfiguration.class)
@Timeout(45)
class ReservationRoomAdminRaceTest {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    static final Instant NOW = Instant.parse("2027-01-05T00:00:00Z");
    static final String PASSWORD = "Room-race-test-2027!";
    static final long GATE = 7_124_005;
    static String hash;
    @DynamicPropertySource static void database(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", DB::getJdbcUrl);
        p.add("spring.datasource.username", DB::getUsername);
        p.add("spring.datasource.password", DB::getPassword);
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired PasswordEncoder passwords;
    final JsonMapper json = JsonMapper.builder().build();
    final List<HttpClient> clients = new ArrayList<>();
    final List<CompletableFuture<HttpResponse<String>>> pending = new ArrayList<>();

    @BeforeEach void fixture() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getURL()).isEqualTo(DB.getJdbcUrl());
        }
        jdbc.execute("TRUNCATE reservations, closures, audit_logs, members, rooms RESTART IDENTITY CASCADE");
        if (hash == null) hash = passwords.encode(PASSWORD);
    }

    @AfterEach void cleanup() throws Exception {
        pending.forEach(future -> future.cancel(true));
        clients.forEach(HttpClient::close);
        clients.clear(); pending.clear();
        // gate 연결은 exercise의 try-with-resources에서 먼저 해제된다.
        try (var connection = rawConnection(); var sql = connection.createStatement()) {
            sql.execute("SET lock_timeout='5s'");
            sql.execute("DROP TRIGGER IF EXISTS http_race_gate ON reservations");
            sql.execute("DROP TRIGGER IF EXISTS http_race_gate ON rooms");
            sql.execute("DROP FUNCTION IF EXISTS http_race_gate()");
        }
    }

    @RepeatedTest(3) void deactivationBeforeBooking() throws Exception {
        exercise(Change.STATUS, false,
                new Expected(409, 200, "INACTIVE", 4, 0, "ROOM_INACTIVE", "ROOM_STATUS_CHANGED", 2));
    }
    @RepeatedTest(3) void bookingBeforeDeactivation() throws Exception {
        exercise(Change.STATUS, true,
                new Expected(201, 200, "INACTIVE", 4, 1, null, "ROOM_STATUS_CHANGED", 2));
    }
    @RepeatedTest(3) void capacityReductionBeforeBooking() throws Exception {
        exercise(Change.CAPACITY, false,
                new Expected(409, 200, "ACTIVE", 1, 0, "ROOM_CAPACITY_EXCEEDED", "ROOM_UPDATED", 2));
    }
    @RepeatedTest(3) void bookingBeforeCapacityReduction() throws Exception {
        exercise(Change.CAPACITY, true,
                new Expected(201, 409, "ACTIVE", 4, 1, "ROOM_CAPACITY_EXCEEDED", null, 1));
    }

    void exercise(Change change, boolean bookingFirst, Expected expected) throws Exception {
        var admin = actor("ADMIN"); var member = actor("USER");
        var created = call(admin, "POST", "/admin/rooms", Map.of(
                "name", "HTTP 경합 검증룸", "location", "가상 2층", "capacity", 4, "status", "ACTIVE"));
        assertThat(created.statusCode()).isEqualTo(201);
        long room = Long.parseLong(value(created, "$.id"));
        var beforeRoom = jdbc.queryForMap("SELECT * FROM rooms WHERE id=?", room);
        installGate(bookingFirst ? "reservations" : "rooms", room);
        var body = Map.of("roomId", Long.toString(room), "startAt", "2027-01-05T10:00:00+09:00",
                "endAt", "2027-01-05T11:00:00+09:00", "attendeeCount", 4);
        String path = "/admin/rooms/" + room + (change == Change.STATUS ? "/status" : "");
        Map<String, Object> patch = change == Change.STATUS ? Map.of("status", "INACTIVE") : Map.of("capacity", 1);
        CompletableFuture<HttpResponse<String>> booking;
        CompletableFuture<HttpResponse<String>> update;
        try (var control = rawConnection()) {
            control.setAutoCommit(false);
            long controlPid;
            try (var sql = control.prepareStatement("SELECT pg_advisory_xact_lock(?), pg_backend_pid()")) {
                sql.setLong(1, GATE);
                try (var result = sql.executeQuery()) { result.next(); controlPid = result.getLong(2); }
            }
            var first = bookingFirst ? send(member, "POST", "/reservations", body)
                    : send(admin, "PATCH", path, patch);
            var winner = awaitBlockedBy(controlPid);
            assertThat(winner.query().toLowerCase()).contains(bookingFirst ? "insert" : "update")
                    .contains(bookingFirst ? "reservations" : "rooms");
            var second = bookingFirst ? send(admin, "PATCH", path, patch)
                    : send(member, "POST", "/reservations", body);
            var waiter = awaitBlockedBy(winner.pid());
            // UPDATE/FK의 우연한 대기가 아니라, 공통 룸 SELECT 잠금에서 기다려야 한다.
            assertThat(waiter.query().toLowerCase()).contains("select").contains("rooms")
                    .containsPattern("\\bfor\\s+(?:no\\s+key\\s+)?update\\b");
            assertThat(List.of(controlPid, winner.pid(), waiter.pid())).doesNotHaveDuplicates();
            assertThat(first.isDone()).isFalse();
            assertThat(second.isDone()).isFalse();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations", Long.class)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isEqualTo(1L);
            control.commit();
            booking = bookingFirst ? first : second;
            update = bookingFirst ? second : first;
        }
        var booked = booking.get(20, TimeUnit.SECONDS);
        var changed = update.get(20, TimeUnit.SECONDS);
        assertThat(booked.statusCode()).as("예약 HTTP 상태").isEqualTo(expected.booking());
        assertThat(changed.statusCode()).as("운영 변경 HTTP 상태").isEqualTo(expected.update());
        if (expected.booking() == 409) assertProblem(booked, expected.conflict());
        if (expected.update() == 409) assertProblem(changed, expected.conflict());
        assertThat(jdbc.queryForObject("SELECT status FROM rooms WHERE id=?", String.class, room)).isEqualTo(expected.status());
        assertThat(jdbc.queryForObject("SELECT capacity FROM rooms WHERE id=?", Integer.class, room)).isEqualTo(expected.capacity());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations", Long.class)).isEqualTo((long) expected.reservations());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM reservations r JOIN rooms m ON m.id=r.room_id
                WHERE r.status='ACTIVE' AND r.end_at>? AND r.attendee_count>m.capacity
                """, Long.class, NOW.atOffset(ZoneOffset.UTC))).isZero();
        if (expected.reservations() == 1) {
            String id = value(booked, "$.id");
            assertThat(value(booked, "$.memberId")).isEqualTo(Long.toString(member.id()));
            assertThat(value(booked, "$.roomId")).isEqualTo(Long.toString(room));
            assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=?", String.class, Long.parseLong(id))).isEqualTo("ACTIVE");
            assertThat(jdbc.queryForObject("SELECT attendee_count FROM reservations WHERE id=?", Integer.class, Long.parseLong(id))).isEqualTo(4);
            assertThat(jdbc.queryForObject("SELECT start_at FROM reservations WHERE id=?", java.time.OffsetDateTime.class, Long.parseLong(id)).toInstant()).isEqualTo(Instant.parse("2027-01-05T01:00:00Z"));
            assertThat(jdbc.queryForObject("SELECT end_at FROM reservations WHERE id=?", java.time.OffsetDateTime.class, Long.parseLong(id)).toInstant()).isEqualTo(Instant.parse("2027-01-05T02:00:00Z"));
            var own = call(member, "GET", "/reservations/" + id, null);
            assertThat(own.statusCode()).isEqualTo(200);
            assertThat(value(own, "$.status")).isEqualTo("ACTIVE");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isEqualTo((long) expected.audits());
        assertThat(jdbc.queryForObject("SELECT actor_id FROM audit_logs WHERE action='ROOM_CREATED'", Long.class)).isEqualTo(admin.id());
        if (expected.action() == null) {
            assertThat(jdbc.queryForMap("SELECT * FROM rooms WHERE id=?", room)).isEqualTo(beforeRoom);
        } else {
            var audit = jdbc.queryForMap("SELECT actor_id,actor_type,resource_type,resource_id,changes FROM audit_logs WHERE action=?", expected.action());
            assertThat(((Number) audit.get("actor_id")).longValue()).isEqualTo(admin.id());
            assertThat(audit.get("actor_type")).isEqualTo("MEMBER");
            assertThat(audit.get("resource_type")).isEqualTo("ROOM");
            assertThat(((Number) audit.get("resource_id")).longValue()).isEqualTo(room);
            assertThat(JsonPath.<List<String>>read(audit.get("changes").toString(), "$.changedFields"))
                    .containsExactly(change == Change.STATUS ? "status" : "capacity");
        }
    }

    void installGate(String table, long room) {
        String column = table.equals("reservations") ? "room_id" : "id";
        jdbc.execute("CREATE FUNCTION http_race_gate() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN "
                + "IF NEW." + column + "=" + room + " THEN PERFORM pg_advisory_xact_lock(" + GATE + "); END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER http_race_gate BEFORE " + (table.equals("reservations") ? "INSERT" : "UPDATE")
                + " ON " + table + " FOR EACH ROW EXECUTE FUNCTION http_race_gate()");
    }

    Waiter awaitBlockedBy(long blocker) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            var rows = jdbc.query("""
                    SELECT pid,query FROM pg_stat_activity
                    WHERE datname=current_database() AND ?=ANY(pg_blocking_pids(pid)) AND wait_event_type='Lock'
                    """, (row, index) -> new Waiter(row.getLong("pid"), row.getString("query")), blocker);
            if (rows.size() == 1) return rows.getFirst();
            assertThat(rows.size()).as("격리 DB의 대기 요청 수").isLessThanOrEqualTo(1);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        throw new AssertionError("실제 PostgreSQL 잠금 대기를 관찰하지 못했습니다: blocker=" + blocker);
    }

    Actor actor(String role) throws Exception {
        String email = "race-" + UUID.randomUUID() + "@example.test";
        long id = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES (?,?,'가상회원',?) RETURNING id", Long.class, email, hash, role);
        var client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build();
        clients.add(client);
        var token = call(new Actor(client, null, id), "GET", "/auth/csrf", null);
        var login = call(new Actor(client, value(token, "$.token"), id), "POST", "/auth/login", Map.of("email", email, "password", PASSWORD));
        assertThat(login.statusCode()).isEqualTo(200);
        token = call(new Actor(client, null, id), "GET", "/auth/csrf", null);
        return new Actor(client, value(token, "$.token"), id);
    }
    HttpResponse<String> call(Actor actor, String method, String path, Object body) throws Exception {
        return actor.client().send(request(actor, method, path, body), HttpResponse.BodyHandlers.ofString());
    }
    CompletableFuture<HttpResponse<String>> send(Actor actor, String method, String path, Object body) throws Exception {
        var future = actor.client().sendAsync(request(actor, method, path, body), HttpResponse.BodyHandlers.ofString());
        pending.add(future); return future;
    }
    HttpRequest request(Actor actor, String method, String path, Object body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json");
        if (actor.csrf() != null) builder.header("X-CSRF-TOKEN", actor.csrf());
        return builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
    }
    Connection rawConnection() throws Exception { return DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()); }
    String value(HttpResponse<String> response, String path) { return JsonPath.read(response.body(), path); }
    void assertProblem(HttpResponse<String> response, String code) {
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(JsonPath.<Integer>read(response.body(), "$.status")).isEqualTo(409);
        assertThat(value(response, "$.code")).isEqualTo(code);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(response.body()).doesNotContain("SQLException", "org.hibernate", PASSWORD);
    }
    enum Change { STATUS, CAPACITY }
    record Expected(int booking, int update, String status, int capacity, int reservations, String conflict, String action, int audits) {}
    record Waiter(long pid, String query) {}
    record Actor(HttpClient client, String csrf, long id) {}
    @TestConfiguration(proxyBeanMethods = false) static class TimeConfiguration {
        @Bean @Primary Clock raceTestClock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    }
}
