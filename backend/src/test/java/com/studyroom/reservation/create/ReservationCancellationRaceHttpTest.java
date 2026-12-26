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
import java.time.OffsetDateTime;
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

/** CC07/CC12: 실제 취소/생성 HTTP 트랜잭션과 커밋 전후의 가시성을 검사한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "studyroom.room-lock.timeout-ms=15000")
@Testcontainers
@Import(ReservationCancellationRaceHttpTest.TimeConfiguration.class)
@Timeout(45)
class ReservationCancellationRaceHttpTest {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    static final Instant NOW = Instant.parse("2027-01-05T00:00:00Z");
    static final String PASSWORD = "Cancel-race-test-2027!";
    static final long GATE = 7_125_007;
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
        try (var connection = rawConnection(); var sql = connection.createStatement()) {
            sql.execute("SET lock_timeout='5s'");
            sql.execute("DROP TRIGGER IF EXISTS cancellation_http_gate ON reservations");
            sql.execute("DROP FUNCTION IF EXISTS cancellation_http_gate()");
        }
    }

    @RepeatedTest(3) void sameRoomCreationWaitsForCancellationCommit() throws Exception {
        var owner = actor(); var next = actor(); long room = room();
        String old = book(owner, room);
        installCancellationGate(old);
        CompletableFuture<HttpResponse<String>> cancellation;
        CompletableFuture<HttpResponse<String>> creation;
        try (var control = rawConnection()) {
            long controlPid = hold(control, "SELECT pg_advisory_xact_lock(?),pg_backend_pid()", GATE);
            cancellation = send(owner, "DELETE", "/reservations/" + old, null);
            var cancelling = awaitBlockedBy(controlPid);
            assertThat(cancelling.query().toLowerCase()).contains("update reservations").contains("cancelled");
            creation = send(next, "POST", "/reservations", booking(room));
            var creating = awaitBlockedBy(cancelling.pid());
            assertRowLock(creating, "rooms");
            assertDistinct(controlPid, cancelling, creating);
            assertThat(cancellation.isDone()).isFalse(); assertThat(creation.isDone()).isFalse();
            assertOriginalActive(old);
            control.commit();
        }
        assertCancelled(cancellation.get(20, TimeUnit.SECONDS));
        assertFinal(owner, old, next, room, creation.get(20, TimeUnit.SECONDS));
    }

    @RepeatedTest(3) void sameRoomCreationBeforeCancellationReturnsConflictThenCanRetry() throws Exception {
        var owner = actor(); var next = actor(); long room = room();
        String old = book(owner, room);
        CompletableFuture<HttpResponse<String>> creation;
        CompletableFuture<HttpResponse<String>> cancellation;
        try (var control = rawConnection()) {
            long controlPid = hold(control, "SELECT pg_backend_pid() FROM rooms WHERE id=? FOR UPDATE", room);
            creation = send(next, "POST", "/reservations", booking(room));
            var creating = awaitBlockedBy(controlPid);
            assertRowLock(creating, "rooms");
            cancellation = send(owner, "DELETE", "/reservations/" + old, null);
            // PostgreSQL의 실제 행 잠금 대기열에서 생성 요청 뒤에 취소가 대기하는지 확인한다.
            var cancelling = awaitBlockedBy(creating.pid());
            assertRowLock(cancelling, "rooms");
            assertDistinct(controlPid, creating, cancelling);
            assertThat(creation.isDone()).isFalse(); assertThat(cancellation.isDone()).isFalse();
            assertOriginalActive(old);
            control.commit();
        }
        assertProblem(creation.get(20, TimeUnit.SECONDS), "RESERVATION_CONFLICT");
        assertCancelled(cancellation.get(20, TimeUnit.SECONDS));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations", Long.class)).isEqualTo(1L);
        assertFinal(owner, old, next, room, call(next, "POST", "/reservations", booking(room)));
    }

    @RepeatedTest(3) void sameMemberOtherRoomSeesUncommittedCancellationAsConflict() throws Exception {
        var owner = actor(); long originalRoom = room(); long nextRoom = room();
        String old = book(owner, originalRoom);
        installCancellationGate(old);
        CompletableFuture<HttpResponse<String>> cancellation;
        try (var control = rawConnection()) {
            long controlPid = hold(control, "SELECT pg_advisory_xact_lock(?),pg_backend_pid()", GATE);
            cancellation = send(owner, "DELETE", "/reservations/" + old, null);
            var cancelling = awaitBlockedBy(controlPid);
            assertThat(cancelling.query().toLowerCase()).contains("update reservations").contains("cancelled");
            // 다른 룸의 생성은 취소의 룸 잠금을 기다리지 않는다. 미커밋 ACTIVE는 아직 충돌이다.
            var creation = send(owner, "POST", "/reservations", booking(nextRoom));
            assertProblem(creation.get(20, TimeUnit.SECONDS), "MEMBER_RESERVATION_CONFLICT");
            assertThat(cancellation.isDone()).isFalse();
            assertThat(awaitBlockedBy(controlPid).pid()).isEqualTo(cancelling.pid());
            assertOriginalActive(old);
            control.commit();
        }
        assertCancelled(cancellation.get(20, TimeUnit.SECONDS));
        assertFinal(owner, old, owner, nextRoom, call(owner, "POST", "/reservations", booking(nextRoom)));
    }

    @RepeatedTest(3) void sameMemberOtherRoomRechecksAfterCancellationCommits() throws Exception {
        var owner = actor(); long originalRoom = room(); long nextRoom = room();
        String old = book(owner, originalRoom);
        CompletableFuture<HttpResponse<String>> creation;
        try (var control = rawConnection()) {
            // NO KEY UPDATE는 생성의 회원 FOR UPDATE를 막고, 취소 기록의 FK KEY SHARE는 허용한다.
            long controlPid = hold(control, "SELECT pg_backend_pid() FROM members WHERE id=? FOR NO KEY UPDATE", owner.id());
            creation = send(owner, "POST", "/reservations", booking(nextRoom));
            var creating = awaitBlockedBy(controlPid);
            assertRowLock(creating, "members");
            assertThat(creating.pid()).isNotEqualTo(controlPid);
            assertOriginalActive(old);
            var cancellation = send(owner, "DELETE", "/reservations/" + old, null);
            assertCancelled(cancellation.get(20, TimeUnit.SECONDS));
            assertThat(creation.isDone()).isFalse();
            assertThat(awaitBlockedBy(controlPid).pid()).isEqualTo(creating.pid());
            assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=?", String.class, Long.parseLong(old))).isEqualTo("CANCELLED");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations", Long.class)).isEqualTo(1L);
            control.commit();
        }
        assertFinal(owner, old, owner, nextRoom, creation.get(20, TimeUnit.SECONDS));
    }

    void assertOriginalActive(String old) {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=?", String.class, Long.parseLong(old))).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT cancelled_at FROM reservations WHERE id=?", OffsetDateTime.class, Long.parseLong(old))).isNull();
    }
    void assertFinal(Actor owner, String old, Actor next, long room, HttpResponse<String> creation) throws Exception {
        assertThat(creation.statusCode()).as("취소 후 신규 예약: %s", creation.body()).isEqualTo(201);
        String id = value(creation, "$.id");
        assertThat(id).isNotEqualTo(old);
        assertThat(value(creation, "$.memberId")).isEqualTo(Long.toString(next.id()));
        assertThat(value(creation, "$.roomId")).isEqualTo(Long.toString(room));
        var cancelled = jdbc.queryForMap("SELECT * FROM reservations WHERE id=?", Long.parseLong(old));
        assertThat(cancelled.get("status")).isEqualTo("CANCELLED");
        assertThat(((Number) cancelled.get("member_id")).longValue()).isEqualTo(owner.id());
        assertThat(((Number) cancelled.get("cancelled_by")).longValue()).isEqualTo(owner.id());
        assertThat(storedTime(old, "cancelled_at")).isEqualTo(NOW);
        var active = jdbc.queryForMap("SELECT * FROM reservations WHERE id=?", Long.parseLong(id));
        assertThat(active.get("status")).isEqualTo("ACTIVE");
        assertThat(((Number) active.get("room_id")).longValue()).isEqualTo(room);
        assertThat(((Number) active.get("member_id")).longValue()).isEqualTo(next.id());
        assertThat(((Number) active.get("attendee_count")).intValue()).isEqualTo(2);
        assertThat(storedTime(id, "start_at")).isEqualTo(Instant.parse("2027-01-05T01:00:00Z"));
        assertThat(storedTime(id, "end_at")).isEqualTo(Instant.parse("2027-01-05T02:00:00Z"));
        assertThat(active.get("cancelled_at")).isNull(); assertThat(active.get("cancelled_by")).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations", Long.class)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE status='ACTIVE'", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM reservations a JOIN reservations b ON a.id<b.id
                AND (a.room_id=b.room_id OR a.member_id=b.member_id)
                WHERE a.status='ACTIVE' AND b.status='ACTIVE' AND a.start_at<b.end_at AND a.end_at>b.start_at
                """, Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM closures", Long.class)).isZero();
        var oldDetail = call(owner, "GET", "/reservations/" + old, null);
        assertThat(oldDetail.statusCode()).isEqualTo(200);
        assertThat(value(oldDetail, "$.status")).isEqualTo("CANCELLED");
        var newDetail = call(next, "GET", "/reservations/" + id, null);
        assertThat(newDetail.statusCode()).isEqualTo(200);
        assertThat(value(newDetail, "$.status")).isEqualTo("ACTIVE");
        assertCancelled(call(owner, "DELETE", "/reservations/" + old, null));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE status='ACTIVE'", Long.class)).isEqualTo(1L);
    }
    Instant storedTime(String id, String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM reservations WHERE id=?", OffsetDateTime.class, Long.parseLong(id)).toInstant();
    }
    void installCancellationGate(String id) {
        jdbc.execute("CREATE FUNCTION cancellation_http_gate() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN "
                + "IF NEW.id=" + Long.parseLong(id) + " AND NEW.status='CANCELLED' THEN PERFORM pg_advisory_xact_lock("
                + GATE + "); END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER cancellation_http_gate BEFORE UPDATE ON reservations FOR EACH ROW EXECUTE FUNCTION cancellation_http_gate()");
    }
    long hold(Connection control, String sql, long key) throws Exception {
        control.setAutoCommit(false);
        try (var statement = control.prepareStatement(sql)) {
            statement.setLong(1, key);
            try (var result = statement.executeQuery()) { assertThat(result.next()).isTrue(); return result.getLong(sql.contains("pg_advisory") ? 2 : 1); }
        }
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
    void assertRowLock(Waiter waiter, String table) {
        assertThat(waiter.query().toLowerCase()).contains("select").contains(table)
                .containsPattern("\\bfor\\s+(?:no\\s+key\\s+)?update\\b");
    }
    void assertDistinct(long control, Waiter first, Waiter second) {
        assertThat(List.of(control, first.pid(), second.pid())).doesNotHaveDuplicates();
    }
    long room() {
        return jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES (?,'가상 2층',4,'ACTIVE') RETURNING id",
                Long.class, "취소 경합 가상룸 " + UUID.randomUUID());
    }
    String book(Actor actor, long room) throws Exception {
        var response = call(actor, "POST", "/reservations", booking(room));
        assertThat(response.statusCode()).isEqualTo(201); return value(response, "$.id");
    }
    Map<String, Object> booking(long room) {
        return Map.of("roomId", Long.toString(room), "startAt", "2027-01-05T10:00:00+09:00",
                "endAt", "2027-01-05T11:00:00+09:00", "attendeeCount", 2);
    }
    Actor actor() throws Exception {
        String email = "cancel-race-" + UUID.randomUUID() + "@example.test";
        long id = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES (?,?,'가상 회원','USER') RETURNING id", Long.class, email, hash);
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
    void assertCancelled(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(204); assertThat(response.body()).isEmpty();
    }
    void assertProblem(HttpResponse<String> response, String code) {
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(JsonPath.<Integer>read(response.body(), "$.status")).isEqualTo(409);
        assertThat(value(response, "$.code")).isEqualTo(code);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(response.body()).doesNotContain("SQLException", "org.hibernate", PASSWORD);
    }
    record Waiter(long pid, String query) {}
    record Actor(HttpClient client, String csrf, long id) {}
    @TestConfiguration(proxyBeanMethods = false) static class TimeConfiguration {
        @Bean @Primary Clock raceTestClock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    }
}
