package com.studyroom.reservation.create;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.*;
import javax.sql.DataSource;
import java.sql.Connection;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(ReservationCreateApiTest.TimeConfiguration.class)
class ReservationCreateApiTest {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", DB::getJdbcUrl);
        p.add("spring.datasource.username", DB::getUsername);
        p.add("spring.datasource.password", DB::getPassword);
    }
    static final Instant NOW = Instant.parse("2027-01-05T00:00:00Z");
    static final String PASSWORD = "Reservation-test-2027!";
    static String hash;
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired MutableClock clock;
    @Autowired DataSource dataSource;
    final JsonMapper json = JsonMapper.builder().build();
    final List<HttpClient> clients = new ArrayList<>();

    @BeforeEach void reset() {
        clock.now.set(NOW);
        jdbc.execute("TRUNCATE reservations, closures, audit_logs, members, rooms RESTART IDENTITY CASCADE");
        if (hash == null) hash = passwords.encode(PASSWORD);
    }
    @AfterEach void cleanup() {
        jdbc.execute("DROP TRIGGER IF EXISTS reservation_test_guard ON reservations");
        jdbc.execute("DROP FUNCTION IF EXISTS reservation_test_guard()");
        clients.forEach(HttpClient::close);
    }

    @Test void createsOwnedActiveReservationAndReturnsContractAfterCommit() throws Exception {
        var actor = user("USER");
        long room = room(4, "ACTIVE");
        var response = post(actor, booking(room));
        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(value(response, "$.id")).matches("[1-9][0-9]*");
        assertThat(value(response, "$.memberId")).isEqualTo(Long.toString(actor.id()));
        assertThat(value(response, "$.roomId")).isEqualTo(Long.toString(room));
        assertThat(value(response, "$.roomName")).isEqualTo("가상룸 " + room);
        assertThat(value(response, "$.status")).isEqualTo("ACTIVE");
        assertThat(Instant.parse(value(response, "$.startAt"))).isEqualTo(Instant.parse("2027-01-05T01:00:00Z"));
        assertThat(Instant.parse(value(response, "$.endAt"))).isEqualTo(Instant.parse("2027-01-05T02:00:00Z"));
        assertThat(JsonPath.<Integer>read(response.body(), "$.attendeeCount")).isEqualTo(2);
        assertThat(JsonPath.<Object>read(response.body(), "$.cancelledAt")).isNull();
        assertThat(JsonPath.<Object>read(response.body(), "$.cancelledBy")).isNull();
        assertThat(Instant.parse(value(response, "$.createdAt"))).isEqualTo(NOW);
        assertThat(Instant.parse(value(response, "$.updatedAt"))).isEqualTo(NOW);
        assertThat(response.body()).doesNotContain("password", "securityVersion", "session", "email");
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE member_id=? AND room_id=? AND status='ACTIVE'",
                Long.class, actor.id(), room)).isEqualTo(1L);
    }

    @ParameterizedTest @MethodSource("malformedFields")
    void rejectsMalformedOrCoercedInput(String field, Object bad) throws Exception {
        var actor = user("USER"); var request = booking(room(4, "ACTIVE"));
        request.put(field, bad);
        assertProblem(post(actor, request), 400, "VALIDATION_ERROR");
        assertThat(count()).isZero();
    }
    static java.util.stream.Stream<Arguments> malformedFields() {
        return java.util.stream.Stream.of(
                Arguments.of("roomId", 1), Arguments.of("roomId", "0"), Arguments.of("roomId", "01"),
                Arguments.of("roomId", "9223372036854775808"), Arguments.of("roomId", null),
                Arguments.of("attendeeCount", 0), Arguments.of("attendeeCount", 101),
                Arguments.of("attendeeCount", "2"), Arguments.of("attendeeCount", 2.5), Arguments.of("attendeeCount", null),
                Arguments.of("startAt", "2027-01-05T10:00:00"), Arguments.of("endAt", "not-a-date"),
                Arguments.of("memberId", "999"), Arguments.of("status", "CANCELLED"));
    }

    @ParameterizedTest @MethodSource("invalidTimes")
    void appliesServerPolicyToTimeRange(String start, String end) throws Exception {
        var request = booking(room(4, "ACTIVE")); request.put("startAt", start); request.put("endAt", end);
        assertProblem(post(user("USER"), request), 400, "INVALID_RESERVATION_TIME");
        assertThat(count()).isZero();
    }
    static java.util.stream.Stream<Arguments> invalidTimes() {
        return java.util.stream.Stream.of(
                Arguments.of("2027-01-05T09:00:00+09:00", "2027-01-05T10:00:00+09:00"),
                Arguments.of("2027-01-05T10:15:00+09:00", "2027-01-05T11:00:00+09:00"),
                Arguments.of("2027-01-05T10:00:00.000000001+09:00", "2027-01-05T11:00:00+09:00"),
                Arguments.of("2027-01-05T10:00:00+09:00", "2027-01-05T10:00:00+09:00"),
                Arguments.of("2027-01-05T10:00:00+09:00", "2027-01-05T09:30:00+09:00"),
                Arguments.of("2027-01-05T10:00:00+09:00", "2027-01-05T13:30:00+09:00"),
                Arguments.of("2027-01-05T21:00:00+09:00", "2027-01-05T22:30:00+09:00"),
                Arguments.of("2027-01-05T21:00:00+09:00", "2027-01-06T00:00:00+09:00"),
                Arguments.of("2027-01-19T10:00:00+09:00", "2027-01-19T11:00:00+09:00"));
    }

    @Test void anonymousRequiresLoginAndStateChangesRequireCsrf() throws Exception {
        long room = room(4, "ACTIVE");
        var client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        clients.add(client);
        var csrf = call(client, "GET", "/api/v1/auth/csrf", null, null);
        assertProblem(post(new Actor(client, value(csrf, "$.token"), 0), booking(room)), 401, "AUTHENTICATION_REQUIRED");
        var actor = user("USER");
        assertProblem(call(actor.client(), "POST", "/api/v1/reservations", json.writeValueAsString(booking(room)), null), 403, "CSRF_INVALID");
        assertThat(count()).isZero();
    }

    @Test void inactiveMissingAndCapacityConflictsAreDistinct() throws Exception {
        var actor = user("USER");
        assertProblem(post(actor, booking(999999)), 404, "ROOM_NOT_FOUND");
        assertProblem(post(actor, booking(room(4, "INACTIVE"))), 409, "ROOM_INACTIVE");
        long room = room(1, "ACTIVE");
        assertProblem(post(actor, booking(room)), 409, "ROOM_CAPACITY_EXCEEDED");
        assertThat(count()).isZero();
    }

    @Test void administratorUsesSamePolicyAndCanBookLastDayAndMaximumDuration() throws Exception {
        var actor = user("ADMIN"); long room = room(4, "ACTIVE");
        var request = booking(room); request.put("attendeeCount", 4);
        request.put("startAt", "2027-01-18T19:00:00+09:00"); request.put("endAt", "2027-01-18T22:00:00+09:00");
        assertThat(post(actor, request).statusCode()).isEqualTo(201);
        request.put("startAt", "2027-01-19T19:00:00+09:00"); request.put("endAt", "2027-01-19T22:00:00+09:00");
        assertProblem(post(actor, request), 400, "INVALID_RESERVATION_TIME");
        assertThat(count()).isEqualTo(1);
    }

    @Test void adjacentIntervalsWorkButRoomAndMemberOverlapsAreRejected() throws Exception {
        var actor = user("USER"); var other = user("USER"); long room = room(4, "ACTIVE");
        assertThat(post(actor, booking(room)).statusCode()).isEqualTo(201);
        assertProblem(post(other, booking(room)), 409, "RESERVATION_CONFLICT");
        assertProblem(post(actor, booking(room(4, "ACTIVE"))), 409, "MEMBER_RESERVATION_CONFLICT");
        var adjacent = booking(room); adjacent.put("startAt", "2027-01-05T11:00:00+09:00"); adjacent.put("endAt", "2027-01-05T11:30:00+09:00");
        assertThat(post(actor, adjacent).statusCode()).isEqualTo(201);
        assertThat(count()).isEqualTo(2);
    }

    @Test void releasedClosureAndCancelledReservationDoNotBlockBooking() throws Exception {
        var actor = user("USER"); long room = room(4, "ACTIVE");
        jdbc.update("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES (?,?,'2027-01-05T01:00:00Z','2027-01-05T02:00:00Z','가상점검','ACTIVE')", room, actor.id());
        assertProblem(post(actor, booking(room)), 409, "RESERVATION_CONFLICT");
        jdbc.update("UPDATE closures SET status='RELEASED',released_by=?,released_at=current_timestamp", actor.id());
        var first = post(actor, booking(room)); assertThat(first.statusCode()).isEqualTo(201);
        jdbc.update("UPDATE reservations SET status='CANCELLED',cancelled_by=member_id,cancelled_at=current_timestamp WHERE id=?", Long.parseLong(value(first, "$.id")));
        assertThat(post(actor, booking(room)).statusCode()).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE status='ACTIVE'", Long.class)).isEqualTo(1);
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(ints = {2, 10})
    void concurrentBookingsOfOneRoomProduceExactlyOneWinner(int requests) throws Exception {
        long room = room(4, "ACTIVE");
        var work = new ArrayList<Callable<HttpResponse<String>>>();
        for (int i = 0; i < requests; i++) {
            Actor actor = user("USER"); work.add(() -> post(actor, booking(room)));
        }
        var responses = concurrent(work);
        assertThat(responses.stream().filter(response -> response.statusCode() == 201)).hasSize(1);
        for (var response : responses) if (response.statusCode() != 201) assertProblem(response, 409, "RESERVATION_CONFLICT");
        assertThat(count()).isEqualTo(1);
        assertNoActiveOverlap();
    }

    @Test void sameMemberBookingDifferentRoomsHasOneWinnerAndOneMemberConflict() throws Exception {
        Actor actor = user("USER"); long a = room(4, "ACTIVE"), b = room(4, "ACTIVE");
        var responses = concurrent(List.of(() -> post(actor, booking(a)), () -> post(actor, booking(b))));
        assertThat(responses.stream().filter(response -> response.statusCode() == 201)).hasSize(1);
        for (var response : responses) if (response.statusCode() != 201) assertProblem(response, 409, "MEMBER_RESERVATION_CONFLICT");
        assertThat(count()).isEqualTo(1); assertNoActiveOverlap();
    }

    @Test void differentMembersCanBookDifferentRoomsConcurrently() throws Exception {
        var a = user("USER"); var b = user("USER"); long one = room(4, "ACTIVE"), two = room(4, "ACTIVE");
        var responses = concurrent(List.of(() -> post(a, booking(one)), () -> post(b, booking(two))));
        assertThat(responses).allSatisfy(response -> assertThat(response.statusCode()).isEqualTo(201));
        assertThat(count()).isEqualTo(2); assertNoActiveOverlap();
    }

    @Test void anotherMemberAndRoomProgressWhileOneRoomIsLocked() throws Exception {
        var first = user("USER"); var second = user("USER"); long a = room(4, "ACTIVE"), b = room(4, "ACTIVE");
        try (var connection = dataSource.getConnection(); var workers = Executors.newSingleThreadExecutor()) {
            hold(connection, a);
            var waiting = workers.submit(() -> post(first, booking(a)));
            awaitBlocked();
            assertThat(post(second, booking(b)).statusCode()).isEqualTo(201);
            assertThat(waiting.isDone()).isFalse();
            connection.commit();
            assertThat(waiting.get(10, TimeUnit.SECONDS).statusCode()).isEqualTo(201);
        }
        assertThat(count()).isEqualTo(2);
    }

    @Test void waitingBookingRechecksClockAfterRoomLock() throws Exception {
        var actor = user("USER"); long room = room(4, "ACTIVE");
        var response = releaseAfterChange(actor, room, connection -> clock.now.set(Instant.parse("2027-01-05T01:00:00Z")));
        assertProblem(response, 400, "INVALID_RESERVATION_TIME"); assertThat(count()).isZero();
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings = {"inactive", "capacity", "closure"})
    void waitingBookingRechecksRoomAndClosureChanges(String change) throws Exception {
        var actor = user("USER"); long room = room(4, "ACTIVE");
        var response = releaseAfterChange(actor, room, connection -> {
            String sql = switch (change) {
                case "inactive" -> "UPDATE rooms SET status='INACTIVE' WHERE id=" + room;
                case "capacity" -> "UPDATE rooms SET capacity=1 WHERE id=" + room;
                default -> "INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES (" + room + "," + actor.id()
                        + ",'2027-01-05T01:00:00Z','2027-01-05T02:00:00Z','잠금 계약 가상 점검','ACTIVE')";
            };
            try (var statement = connection.createStatement()) { statement.executeUpdate(sql); }
        });
        assertProblem(response, 409, switch (change) {
            case "inactive" -> "ROOM_INACTIVE"; case "capacity" -> "ROOM_CAPACITY_EXCEEDED"; default -> "RESERVATION_CONFLICT";
        });
        assertThat(count()).isZero();
    }

    @Test void realLockTimeoutIs503AndDoesNotStoreReservation() throws Exception {
        var actor = user("USER"); long room = room(4, "ACTIVE");
        try (var connection = dataSource.getConnection()) {
            hold(connection, room);
            assertProblem(post(actor, booking(room)), 503, "SERVICE_TEMPORARILY_UNAVAILABLE");
            connection.rollback();
        }
        assertThat(count()).isZero();
    }

    @ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings = {"room", "member"})
    void actualExclusionFailureDuringInsertRollsBackAndUsesSpecificConflict(String constraint) throws Exception {
        var actor = user("USER"); var other = user("USER"); long a = room(4, "ACTIVE"), b = room(4, "ACTIVE");
        long innerMember = constraint.equals("room") ? other.id() : actor.id();
        long innerRoom = constraint.equals("room") ? a : b;
        trigger("IF pg_trigger_depth()=1 THEN INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES ("
                + innerMember + "," + innerRoom + ",NEW.start_at,NEW.end_at,1,'ACTIVE'); END IF;");
        assertProblem(post(actor, booking(a)), 409, constraint.equals("room") ? "RESERVATION_CONFLICT" : "MEMBER_RESERVATION_CONFLICT");
        assertThat(count()).isZero();
    }

    @ParameterizedTest @MethodSource("databaseFailures")
    void databaseFailuresAreMappedWithoutSqlLeakOrPartialWrite(String state, int status, String code) throws Exception {
        var actor = user("USER"); long room = room(4, "ACTIVE");
        trigger("RAISE EXCEPTION 'sensitive-sql-fixture' USING ERRCODE='" + state + "', CONSTRAINT='unrecognized_guard';");
        var response = post(actor, booking(room));
        assertProblem(response, status, code);
        assertThat(response.body()).doesNotContain("sensitive-sql-fixture", "unrecognized_guard", state);
        assertThat(count()).isZero();
    }
    static java.util.stream.Stream<Arguments> databaseFailures() {
        return java.util.stream.Stream.of(Arguments.of("40P01", 503, "SERVICE_TEMPORARILY_UNAVAILABLE"),
                Arguments.of("23514", 500, "INTERNAL_SERVER_ERROR"), Arguments.of("P0001", 500, "INTERNAL_SERVER_ERROR"));
    }

    @Test void deferredCommitFailureNeverReturns201AndRollsBackInsertedRow() throws Exception {
        var actor = user("USER"); long room = room(4, "ACTIVE");
        jdbc.execute("CREATE FUNCTION reservation_test_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'deferred-sensitive-fixture' USING ERRCODE='P0001'; END $$");
        jdbc.execute("CREATE CONSTRAINT TRIGGER reservation_test_guard AFTER INSERT ON reservations DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reservation_test_guard()");
        var response = post(actor, booking(room));
        assertProblem(response, 500, "INTERNAL_SERVER_ERROR");
        assertThat(response.body()).doesNotContain("deferred-sensitive-fixture");
        assertThat(count()).isZero();
    }

    void trigger(String body) {
        jdbc.execute("CREATE FUNCTION reservation_test_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN " + body + " RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER reservation_test_guard BEFORE INSERT ON reservations FOR EACH ROW EXECUTE FUNCTION reservation_test_guard()");
    }
    List<HttpResponse<String>> concurrent(List<Callable<HttpResponse<String>>> requests) throws Exception {
        var ready = new CountDownLatch(requests.size()); var go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(requests.size())) {
            var futures = new ArrayList<Future<HttpResponse<String>>>();
            for (var request : requests) futures.add(pool.submit(() -> { ready.countDown(); go.await(); return request.call(); }));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue(); go.countDown();
            var responses = new ArrayList<HttpResponse<String>>();
            for (var future : futures) responses.add(future.get(15, TimeUnit.SECONDS));
            return responses;
        }
    }
    void hold(Connection connection, long room) throws Exception {
        connection.setAutoCommit(false);
        try (var statement = connection.prepareStatement("SELECT id FROM rooms WHERE id=? FOR UPDATE")) {
            statement.setLong(1, room); statement.executeQuery().close();
        }
    }
    HttpResponse<String> releaseAfterChange(Actor actor, long room, Change change) throws Exception {
        try (var connection = dataSource.getConnection(); var worker = Executors.newSingleThreadExecutor()) {
            hold(connection, room);
            var result = worker.submit(() -> post(actor, booking(room)));
            awaitBlocked(); change.run(connection); connection.commit();
            return result.get(10, TimeUnit.SECONDS);
        }
    }
    void awaitBlocked() throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (System.nanoTime() < deadline) {
            int waiting = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid() AND cardinality(pg_blocking_pids(pid))>0", Integer.class);
            if (waiting > 0) return;
            Thread.sleep(10);
        }
        throw new AssertionError("실제 DB의 예약 요청 잠금 대기를 관찰하지 못했습니다.");
    }
    void assertNoActiveOverlap() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations a JOIN reservations b ON a.id<b.id AND a.status='ACTIVE' AND b.status='ACTIVE' AND (a.room_id=b.room_id OR a.member_id=b.member_id) AND a.start_at<b.end_at AND a.end_at>b.start_at", Long.class)).isZero();
    }
    @FunctionalInterface interface Change { void run(Connection connection) throws Exception; }

    long count() { return jdbc.queryForObject("SELECT count(*) FROM reservations", Long.class); }
    void assertProblem(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(value(response, "$.type")).isEqualTo("about:blank");
        assertThat(value(response, "$.title")).isNotBlank();
        assertThat(JsonPath.<Integer>read(response.body(), "$.status")).isEqualTo(status);
        assertThat(value(response, "$.detail")).isEqualTo(value(response, "$.message")).isNotBlank();
        assertThat(value(response, "$.instance")).isEqualTo("/api/v1/reservations");
        assertThat(value(response, "$.code")).isEqualTo(code);
        assertThat(JsonPath.<List<?>>read(response.body(), "$.fieldErrors")).isNotNull();
        assertThat(value(response, "$.traceId")).isNotBlank();
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(response.body()).doesNotContain("org.hibernate", "SQLException", "reservations_room_active_no_overlap", PASSWORD);
    }

    long room(int capacity, String status) {
        long id = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES (?, '가상2층', ?, ?) RETURNING id",
                Long.class, "임시 " + UUID.randomUUID(), capacity, status);
        jdbc.update("UPDATE rooms SET name=? WHERE id=?", "가상룸 " + id, id);
        return id;
    }
    Actor user(String role) throws Exception {
        String email = "reservation-" + UUID.randomUUID() + "@example.test";
        long id = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES (?, ?, '가상회원', ?) RETURNING id",
                Long.class, email, hash, role);
        var client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        clients.add(client);
        var csrf = call(client, "GET", "/api/v1/auth/csrf", null, null);
        var login = call(client, "POST", "/api/v1/auth/login", json.writeValueAsString(Map.of("email", email, "password", PASSWORD)), value(csrf, "$.token"));
        assertThat(login.statusCode()).isEqualTo(200);
        csrf = call(client, "GET", "/api/v1/auth/csrf", null, null);
        return new Actor(client, value(csrf, "$.token"), id);
    }
    Map<String, Object> booking(long room) {
        return new HashMap<>(Map.of("roomId", Long.toString(room), "startAt", "2027-01-05T10:00:00+09:00",
                "endAt", "2027-01-05T11:00:00+09:00", "attendeeCount", 2));
    }
    HttpResponse<String> post(Actor actor, Object request) throws Exception {
        return call(actor.client(), "POST", "/api/v1/reservations", json.writeValueAsString(request), actor.csrf());
    }
    HttpResponse<String> call(HttpClient client, String method, String path, String body, String csrf) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json");
        if (csrf != null) request.header("X-CSRF-TOKEN", csrf);
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
    String value(HttpResponse<String> response, String path) { return JsonPath.read(response.body(), path); }
    record Actor(HttpClient client, String csrf, long id) {}
    @TestConfiguration(proxyBeanMethods = false) static class TimeConfiguration {
        @Bean @Primary MutableClock reservationTestClock() { return new MutableClock(); }
    }
    static class MutableClock extends Clock {
        final AtomicReference<Instant> now = new AtomicReference<>(NOW);
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant(), zone); }
        @Override public Instant instant() { return now.get(); }
    }
}
