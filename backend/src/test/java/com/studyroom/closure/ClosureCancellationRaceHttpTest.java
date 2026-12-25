package com.studyroom.closure;

import static org.assertj.core.api.Assertions.assertThat;
import com.jayway.jsonpath.JsonPath;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
@Testcontainers @Import(ClosureCancellationRaceHttpTest.TimeConfiguration.class)
class ClosureCancellationRaceHttpTest {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void database(DynamicPropertyRegistry p) { p.add("spring.datasource.url", DB::getJdbcUrl); p.add("spring.datasource.username", DB::getUsername); p.add("spring.datasource.password", DB::getPassword); }
    @TestConfiguration(proxyBeanMethods = false) static class TimeConfiguration {
        @Bean @Primary Clock fixedClock() { return Clock.fixed(Instant.parse("2027-01-05T00:00:00Z"), ZoneOffset.UTC); }
    }
    private static final String PASSWORD = "Closure-test-only-2027!";
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired PasswordEncoder passwords;
    final JsonMapper json = JsonMapper.builder().build();
    final List<HttpClient> clients = new ArrayList<>();
    @BeforeEach void clear() { jdbc.execute("TRUNCATE reservations,closures,audit_logs,members,rooms RESTART IDENTITY CASCADE"); }
    @AfterEach void cleanup() { clients.forEach(HttpClient::close); }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void cancellationAndClosureUseSameRoomLock(boolean cancelFirst) throws Exception {
        var owner = login("USER"); var operator = login("ADMIN");
        long room = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES ('가상 경합 룸','2층',4,'ACTIVE') RETURNING id", Long.class);
        long reservation = jdbc.queryForObject("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES (?,?,'2027-01-05T01:00:00Z','2027-01-05T02:00:00Z',2,'ACTIVE') RETURNING id", Long.class, owner.id(), room);
        var request = Map.of("roomId", Long.toString(room), "startAt", "2027-01-05T10:00:00+09:00", "endAt", "2027-01-05T11:00:00+09:00", "reason", "가상 점검");
        try (var hold = dataSource.getConnection(); var workers = Executors.newFixedThreadPool(2)) {
            hold.setAutoCommit(false);
            try (var statement = hold.prepareStatement("SELECT id FROM rooms WHERE id=? FOR UPDATE")) { statement.setLong(1,room); statement.executeQuery().close(); }
            Callable<HttpResponse<String>> cancel = () -> call(owner, "DELETE", "/api/v1/reservations/"+reservation, null);
            Callable<HttpResponse<String>> closure = () -> call(operator, "POST", "/api/v1/admin/closures", request);
            var first = workers.submit(cancelFirst ? cancel : closure); awaitBlocked(1);
            var second = workers.submit(cancelFirst ? closure : cancel); awaitBlocked(2);
            hold.commit();
            var firstResult = first.get(10,TimeUnit.SECONDS); var secondResult = second.get(10,TimeUnit.SECONDS);
            var cancelled = cancelFirst ? firstResult : secondResult;
            var blocked = cancelFirst ? secondResult : firstResult;
            assertThat(cancelled.statusCode()).isEqualTo(204);
            if (cancelFirst) assertThat(blocked.statusCode()).isEqualTo(201);
            else { assertThat(blocked.statusCode()).isEqualTo(409); assertThat(JsonPath.<String>read(blocked.body(), "$.code")).isEqualTo("CLOSURE_CONFLICT"); }
            assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=?",String.class,reservation)).isEqualTo("CANCELLED");
            assertThat(jdbc.queryForObject("SELECT cancelled_by FROM reservations WHERE id=?",Long.class,reservation)).isEqualTo(owner.id());
            assertThat(jdbc.queryForObject("SELECT count(*) FROM closures WHERE status='ACTIVE'",Long.class)).isEqualTo(cancelFirst ? 1L : 0L);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_type='CLOSURE'",Long.class)).isEqualTo(cancelFirst ? 1L : 0L);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations r JOIN closures c ON r.room_id=c.room_id AND r.status='ACTIVE' AND c.status='ACTIVE' AND r.start_at<c.end_at AND r.end_at>c.start_at", Long.class)).isZero();
        }
    }
    void awaitBlocked(int expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (System.nanoTime() < deadline) {
            int waiting = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid() AND cardinality(pg_blocking_pids(pid))>0", Integer.class);
            if (waiting >= expected) return;
            Thread.sleep(10);
        }
        throw new AssertionError("요청 " + expected + "건의 잠금 대기를 관찰하지 못했습니다.");
    }
    Actor login(String role) throws Exception {
        String email = "closure-race-" + UUID.randomUUID() + "@example.test";
        long id = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES (?,?,'가상 회원',?) RETURNING id",Long.class,email,passwords.encode(PASSWORD),role);
        HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build(); clients.add(client);
        Actor temp = new Actor(client,"",id);
        String token = JsonPath.read(call(temp,"GET","/api/v1/auth/csrf",null).body(),"$.token");
        assertThat(call(new Actor(client,token,id),"POST","/api/v1/auth/login",Map.of("email",email,"password",PASSWORD)).statusCode()).isEqualTo(200);
        token = JsonPath.read(call(temp,"GET","/api/v1/auth/csrf",null).body(),"$.token");
        return new Actor(client,token,id);
    }
    HttpResponse<String> call(Actor actor,String method,String path,Object body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(15)).header("Content-Type","application/json");
        if (!actor.csrf().isEmpty()) request.header("X-CSRF-TOKEN",actor.csrf());
        request.method(method,body==null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return actor.client().send(request.build(),HttpResponse.BodyHandlers.ofString());
    }
    record Actor(HttpClient client,String csrf,long id) {}
}
