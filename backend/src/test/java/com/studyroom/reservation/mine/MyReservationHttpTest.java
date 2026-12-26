package com.studyroom.reservation.mine;

import static org.assertj.core.api.Assertions.assertThat;
import com.jayway.jsonpath.JsonPath;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** 실제 서버·세션·PostgreSQL에서 본인 범위와 응답 계약을 검증한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MyReservationHttpTest {
    static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    static { DB.start(); }
    @DynamicPropertySource static void db(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url",DB::getJdbcUrl); p.add("spring.datasource.username",DB::getUsername); p.add("spring.datasource.password",DB::getPassword);
    }
    @AfterAll static void stop() { DB.stop(); }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired javax.sql.DataSource datasource;
    final JsonMapper json = JsonMapper.builder().build();
    final String password = "Test-only-pass-2026!";
    final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    long user, other, admin, room, foreignReservation;

    @BeforeEach void setup() {
        jdbc.execute("TRUNCATE audit_logs,reservations,closures,rooms,members RESTART IDENTITY CASCADE");
        String hash = passwords.encode(password);
        user = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES ('mine@example.test',?,'가상 사용자','USER') RETURNING id",Long.class,hash);
        other = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES ('other@example.test',?,'다른 사용자','USER') RETURNING id",Long.class,hash);
        admin = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES ('admin@example.test',?,'가상 관리자','ADMIN') RETURNING id",Long.class,hash);
        room = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES ('비활성 룸','1층',8,'INACTIVE') RETURNING id",Long.class);
        jdbc.update("INSERT INTO reservations(id,member_id,room_id,start_at,end_at,attendee_count,status) OVERRIDING SYSTEM VALUE VALUES (9007199254740993,?,?, '2030-01-02T00:00Z','2030-01-02T01:00Z',2,'ACTIVE')",user,room);
        jdbc.update("INSERT INTO reservations(id,member_id,room_id,start_at,end_at,attendee_count,status,cancelled_at,cancelled_by) OVERRIDING SYSTEM VALUE VALUES (9007199254740994,?,?, '2030-01-02T00:00Z','2030-01-02T01:00Z',2,'CANCELLED','2029-12-01T00:00Z',?)",user,room,user);
        foreignReservation = jdbc.queryForObject("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES (?,?,'2030-01-03T00:00Z','2030-01-03T01:00Z',1,'ACTIVE') RETURNING id",Long.class,other,room);
    }

    @Test void anonymousIsRejectedAndOnlyOwnedRowsAreReturned() throws Exception {
        assertCode(get("/reservations/me"),401,"AUTHENTICATION_REQUIRED");
        login("mine@example.test");
        var all=get("/reservations/me");
        assertThat(all.statusCode()).isEqualTo(200);
        assertThat(all.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(JsonPath.<Integer>read(all.body(),"$.totalElements")).isEqualTo(2);
        assertThat(JsonPath.<String>read(all.body(),"$.content[0].id")).isEqualTo("9007199254740994");
        assertThat(JsonPath.<String>read(all.body(),"$.content[1].id")).isEqualTo("9007199254740993");
        assertThat(JsonPath.<String>read(all.body(),"$.content[0].roomName")).isEqualTo("비활성 룸");
        assertThat(all.body()).doesNotContain("other@example.test","password_hash","securityVersion");
        var page=get("/reservations/me?page=1&size=1&status=ACTIVE");
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Integer>read(page.body(),"$.totalElements")).isEqualTo(1);
        assertThat(JsonPath.<java.util.List<?>>read(page.body(),"$.content")).isEmpty();
        var detail=get("/reservations/9007199254740994");
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(detail.body(),"$.cancelledBy")).isEqualTo(Long.toString(user));
        assertThat(JsonPath.<String>read(detail.body(),"$.status")).isEqualTo("CANCELLED");
    }

    @Test void foreignAndMissingAreIndistinguishableEvenForAdmin() throws Exception {
        login("mine@example.test");
        var foreign=get("/reservations/"+foreignReservation);
        var missing=get("/reservations/9999999");
        assertCode(foreign,404,"RESERVATION_NOT_FOUND"); assertCode(missing,404,"RESERVATION_NOT_FOUND");
        assertThat(JsonPath.<String>read(foreign.body(),"$.detail")).isEqualTo(JsonPath.<String>read(missing.body(),"$.detail"));
        var adminClient=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
        login(adminClient,"admin@example.test");
        assertCode(get(adminClient,"/reservations/9007199254740993"),404,"RESERVATION_NOT_FOUND");
        String adminToken=JsonPath.read(get(adminClient,"/auth/csrf").body(),"$.token");
        assertCode(delete(adminClient,"/reservations/9007199254740993",adminToken),404,"RESERVATION_NOT_FOUND");
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=9007199254740993",String.class)).isEqualTo("ACTIVE");
    }

    @Test void invalidParametersAre400WithoutLeakingInternalDetails() throws Exception {
        login("mine@example.test");
        for (String path : new String[]{"/reservations/me?page=-1","/reservations/me?size=0","/reservations/me?size=101", "/reservations/me?status=UNKNOWN", "/reservations/0", "/reservations/01", "/reservations/9223372036854775808"}) {
            var response=get(path); assertCode(response,400,"VALIDATION_ERROR");
            assertThat(response.body()).doesNotContain("org.postgresql","SELECT ","password_hash");
        }
    }
    @Test void cancellationRequiresCsrfPreservesOwnershipAndIsIdempotent() throws Exception {
        login("mine@example.test");
        var withoutToken=delete("/reservations/9007199254740993",null);
        assertCode(withoutToken,403,"CSRF_INVALID");
        String token=JsonPath.read(get("/auth/csrf").body(),"$.token");
        assertCode(delete("/reservations/"+foreignReservation,token),404,"RESERVATION_NOT_FOUND");
        assertCode(delete("/reservations/9999999",token),404,"RESERVATION_NOT_FOUND");
        var cancelled=delete("/reservations/9007199254740993",token);
        assertThat(cancelled.statusCode()).isEqualTo(204);
        assertThat(cancelled.body()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=9007199254740993",String.class)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT cancelled_by FROM reservations WHERE id=9007199254740993",Long.class)).isEqualTo(user);
        var first=jdbc.queryForObject("SELECT cancelled_at FROM reservations WHERE id=9007199254740993",java.time.OffsetDateTime.class);
        assertThat(first).isNotNull();
        assertThat(delete("/reservations/9007199254740993",token).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT cancelled_at FROM reservations WHERE id=9007199254740993",java.time.OffsetDateTime.class)).isEqualTo(first);
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=?",String.class,foreignReservation)).isEqualTo("ACTIVE");
    }

    @Test void startedActiveIsConflictButCancelledPastIsIdempotent() throws Exception {
        jdbc.update("UPDATE reservations SET start_at='2020-01-02T00:00Z',end_at='2020-01-02T01:00Z' WHERE id IN (9007199254740993,9007199254740994)");
        login("mine@example.test");
        String token=JsonPath.read(get("/auth/csrf").body(),"$.token");
        assertCode(delete("/reservations/9007199254740993",token),409,"RESERVATION_ALREADY_STARTED");
        assertThat(delete("/reservations/9007199254740994",token).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=9007199254740993",String.class)).isEqualTo("ACTIVE");
    }
    @Test void waitsForRoomLockAndRechecksUpdatedStartBeforeCancelling() throws Exception {
        login("mine@example.test");
        String token=JsonPath.read(get("/auth/csrf").body(),"$.token");
        try (var connection=datasource.getConnection(); var workers=java.util.concurrent.Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try (var lock=connection.prepareStatement("SELECT id FROM rooms WHERE id=? FOR UPDATE")) {
                lock.setLong(1,room); lock.executeQuery().close();
            }
            var request=workers.submit(() -> delete("/reservations/9007199254740993",token));
            try {
                long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
                boolean waiting=false;
                while (System.nanoTime()<deadline && !waiting) {
                    waiting=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock' AND query ILIKE '%rooms%')",Boolean.class));
                    if (!waiting) Thread.sleep(20);
                }
                assertThat(waiting).as("별도 HTTP 트랜잭션이 룸 행 잠금을 기다려야 한다").isTrue();
                try (var update=connection.prepareStatement("UPDATE reservations SET start_at=CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE id=9007199254740993")) {
                    assertThat(update.executeUpdate()).isEqualTo(1);
                }
                connection.commit();
                assertCode(request.get(8,java.util.concurrent.TimeUnit.SECONDS),409,"RESERVATION_ALREADY_STARTED");
            } finally { if (!connection.getAutoCommit()) connection.rollback(); }
        }
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=9007199254740993",String.class)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT cancelled_at FROM reservations WHERE id=9007199254740993",java.time.OffsetDateTime.class)).isNull();
    }

    @Test void lockTimeoutReturnsTemporaryFailureWithoutCancellation() throws Exception {
        login("mine@example.test");
        String token=JsonPath.read(get("/auth/csrf").body(),"$.token");
        try (var connection=datasource.getConnection()) {
            connection.setAutoCommit(false);
            try (var lock=connection.prepareStatement("SELECT id FROM rooms WHERE id=? FOR UPDATE")) {
                lock.setLong(1,room); lock.executeQuery().close();
            }
            try {
                var response=delete("/reservations/9007199254740993",token);
                assertCode(response,503,"SERVICE_TEMPORARILY_UNAVAILABLE");
                assertThat(response.body()).doesNotContain("SELECT", "lock_timeout", "org.postgresql");
            } finally { connection.rollback(); }
        }
        assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=9007199254740993",String.class)).isEqualTo("ACTIVE");
    }

    HttpResponse<String> delete(String path,String token) throws Exception { return delete(client,path,token); }
    HttpResponse<String> delete(HttpClient c,String path,String token) throws Exception {
        var b=HttpRequest.newBuilder(uri(path)).DELETE();
        if (token!=null) b.header("X-CSRF-TOKEN",token);
        return c.send(b.build(),HttpResponse.BodyHandlers.ofString());
    }

    void login(String email) throws Exception { login(client,email); }
    void login(HttpClient c,String email) throws Exception {
        var token=get(c,"/auth/csrf");
        String csrf=JsonPath.read(token.body(),"$.token");
        var request=HttpRequest.newBuilder(uri("/auth/login")).header("Content-Type","application/json").header("X-CSRF-TOKEN",csrf)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("email",email,"password",password)))).build();
        assertThat(c.send(request,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
    }
    HttpResponse<String> get(String path) throws Exception { return get(client,path); }
    HttpResponse<String> get(HttpClient c,String path) throws Exception { return c.send(HttpRequest.newBuilder(uri(path)).GET().build(),HttpResponse.BodyHandlers.ofString()); }
    URI uri(String path) { return URI.create("http://127.0.0.1:"+port+"/api/v1"+path); }
    void assertCode(HttpResponse<String> response,int status,String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(JsonPath.<String>read(response.body(),"$.code")).isEqualTo(code);
        assertThat(JsonPath.<String>read(response.body(),"$.type")).isEqualTo("about:blank");
    }
}
