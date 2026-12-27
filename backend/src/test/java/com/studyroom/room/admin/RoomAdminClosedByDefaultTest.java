package com.studyroom.room.admin;

import static org.assertj.core.api.Assertions.assertThat;
import com.jayway.jsonpath.JsonPath;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** 테스트 보안 체인 없이 실제 로그인·쿠키·CSRF와 관리자 감사 기록을 검증한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RoomAdminClosedByDefaultTest {
    static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    static { DB.start(); }
    @DynamicPropertySource static void database(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", DB::getJdbcUrl);
        p.add("spring.datasource.username", DB::getUsername);
        p.add("spring.datasource.password", DB::getPassword);
    }
    @AfterAll static void stop() { DB.stop(); }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    String csrf;

    @Test void realSessionEnforcesRoleCsrfAndRevocationAndRecordsActor() throws Exception {
        String email = "admin-test-" + UUID.randomUUID() + "@example.test";
        String password = "Test-only-pass-2026!";
        assertThat(call("GET", "/admin/rooms", null, false).statusCode()).isEqualTo(401);
        token();
        assertThat(call("POST", "/auth/signup", Map.of("name", "가상 운영자", "email", email, "password", password, "passwordConfirmation", password), true).statusCode()).isEqualTo(201);
        assertThat(call("POST", "/auth/login", Map.of("email", email, "password", password), true).statusCode()).isEqualTo(200);
        assertThat(call("GET", "/admin/rooms", null, false).statusCode()).isEqualTo(403);
        jdbc.update("UPDATE members SET role='ADMIN', security_version=security_version+1 WHERE email=?", email);
        assertThat(call("GET", "/admin/rooms", null, false).statusCode()).isEqualTo(401);
        token();
        assertThat(call("POST", "/auth/login", Map.of("email", email, "password", password), true).statusCode()).isEqualTo(200);
        assertThat(call("GET", "/admin/rooms", null, false).statusCode()).isEqualTo(200);
        var body = Map.of("name", "실제 세션 룸", "location", "1층", "capacity", 4, "status", "ACTIVE");
        assertThat(call("POST", "/admin/rooms", body, false).statusCode()).isEqualTo(403);
        token();
        var created = call("POST", "/admin/rooms", body, true);
        assertThat(created.statusCode()).isEqualTo(201);
        String roomId = JsonPath.read(created.body(), "$.id");
        Long actor = jdbc.queryForObject("SELECT id FROM members WHERE email=?", Long.class, email);
        assertThat(jdbc.queryForObject("SELECT actor_id FROM audit_logs WHERE resource_type='ROOM' AND resource_id=?", Long.class, Long.parseLong(roomId))).isEqualTo(actor);
        assertThat(call("PATCH", "/admin/rooms/" + roomId + "/status", Map.of("status", "INACTIVE"), true).statusCode()).isEqualTo(200);
        jdbc.update("UPDATE members SET role='USER', security_version=security_version+1 WHERE email=?", email);
        assertThat(call("GET", "/admin/rooms", null, false).statusCode()).isEqualTo(401);
    }
    void token() throws Exception {
        var response = call("GET", "/auth/csrf", null, false);
        assertThat(response.statusCode()).isEqualTo(200);
        csrf = JsonPath.read(response.body(), "$.token");
    }
    HttpResponse<String> call(String method, String path, Object body, boolean withCsrf) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .timeout(java.time.Duration.ofSeconds(15)).header("Content-Type", "application/json");
        if (withCsrf) request.header("X-CSRF-TOKEN", csrf);
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
