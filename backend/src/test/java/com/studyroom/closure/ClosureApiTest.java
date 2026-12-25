package com.studyroom.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest @AutoConfigureMockMvc @Testcontainers @Import(ClosureApiTest.Config.class)
class ClosureApiTest {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void database(DynamicPropertyRegistry p) { p.add("spring.datasource.url", DB::getJdbcUrl); p.add("spring.datasource.username", DB::getUsername); p.add("spring.datasource.password", DB::getPassword); }
    @TestConfiguration static class Config {
        @Bean @Primary Clock fixedClock() { return Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC); }
        @Bean @Order(0) SecurityFilterChain testSecurity(HttpSecurity http) throws Exception {
            return http.securityMatcher("/api/v1/admin/closures", "/api/v1/admin/closures/**").authorizeHttpRequests(auth -> auth.anyRequest().hasRole("ADMIN"))
                    .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))).build();
        }
    }
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired javax.sql.DataSource dataSource;
    long admin, other, room;
    @BeforeEach void setup() {
        jdbc.execute("TRUNCATE audit_logs,reservations,closures,rooms,members RESTART IDENTITY CASCADE");
        admin=jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES ('a@example.test','fake','관리자','ADMIN') RETURNING id", Long.class);
        other=jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES ('b@example.test','fake','다른 관리자','ADMIN') RETURNING id", Long.class);
        room=jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES ('가상 룸','2층',4,'ACTIVE') RETURNING id", Long.class);
    }
    String payload(String start, String end) { return "{\"roomId\":\""+room+"\",\"startAt\":\""+start+"\",\"endAt\":\""+end+"\",\"reason\":\"청소\"}"; }
    String create(String start, String end) throws Exception {
        var r=mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(payload(start,end)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.createdBy").value(""+admin)).andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    }
    @Test void createsListsAndReleasesInactiveRoomAndRepeatsWithoutExtraAudit() throws Exception {
        String id=create("2027-01-02T10:00:00+09:00","2027-01-02T11:00:00+09:00");
        mvc.perform(get("/api/v1/admin/closures?roomId="+room+"&status=ACTIVE").with(user(""+admin).roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(id)).andExpect(jsonPath("$.totalElements").value(1));
        jdbc.update("UPDATE rooms SET status='INACTIVE' WHERE id=?",room);
        mvc.perform(delete("/api/v1/admin/closures/"+id).with(user(""+other).roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/admin/closures/"+id).with(user(""+other).roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT status FROM closures WHERE id=?", String.class, Long.parseLong(id))).isEqualTo("RELEASED");
        assertThat(jdbc.queryForObject("SELECT released_by FROM closures WHERE id=?", Long.class, Long.parseLong(id))).isEqualTo(other);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_type='CLOSURE'", Long.class)).isEqualTo(2);
    }
    @Test void overlappingReservationAndClosureRejectedButAdjacentPermitted() throws Exception {
        jdbc.update("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES (?,?,'2027-01-02T01:00:00Z','2027-01-02T02:00:00Z',1,'ACTIVE')",admin,room);
        mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(payload("2027-01-02T10:30:00+09:00","2027-01-02T11:30:00+09:00")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLOSURE_CONFLICT"));
        create("2027-01-02T11:00:00+09:00","2027-01-02T11:30:00+09:00");
        mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(payload("2027-01-02T11:00:00+09:00","2027-01-02T11:30:00+09:00")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLOSURE_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM closures",Long.class)).isEqualTo(1);
    }
    @Test void checksAuthCsrfInactiveAndBadInput() throws Exception {
        mvc.perform(get("/api/v1/admin/closures")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/closures").with(user("2").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{}")) .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/closures?size=101").with(user(""+admin).roles("ADMIN"))).andExpect(status().isBadRequest());
        jdbc.update("UPDATE rooms SET status='INACTIVE' WHERE id=?",room);
        mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(payload("2027-01-02T10:00:00+09:00","2027-01-02T11:00:00+09:00")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_INACTIVE"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM closures",Long.class)).isZero();
    }
    @Test void concurrentOverlappingClosuresHaveOneWinnerAndOneConflict() throws Exception {
        String request = payload("2027-01-02T10:00:00+09:00", "2027-01-02T11:00:00+09:00");
        try (var held = dataSource.getConnection(); var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            held.setAutoCommit(false);
            try (var sql = held.prepareStatement("SELECT id FROM rooms WHERE id=? FOR UPDATE")) { sql.setLong(1, room); sql.executeQuery().close(); }
            java.util.concurrent.Callable<org.springframework.test.web.servlet.MvcResult> first = () -> mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request)).andReturn();
            java.util.concurrent.Callable<org.springframework.test.web.servlet.MvcResult> second = () -> mvc.perform(post("/api/v1/admin/closures").with(user(""+other).roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request)).andReturn();
            var a = pool.submit(first); var b = pool.submit(second);
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2); int waiting = 0;
            while (System.nanoTime() < deadline) {
                waiting = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid() AND cardinality(pg_blocking_pids(pid))>0", Integer.class);
                if (waiting >= 2) break;
                Thread.sleep(10);
            }
            assertThat(waiting).isGreaterThanOrEqualTo(2); held.commit();
            var responses = java.util.List.of(a.get(10,java.util.concurrent.TimeUnit.SECONDS).getResponse(), b.get(10,java.util.concurrent.TimeUnit.SECONDS).getResponse());
            assertThat(responses.stream().map(r -> r.getStatus()).sorted().toList()).containsExactly(201,409);
            var conflict = responses.stream().filter(r -> r.getStatus()==409).findFirst().orElseThrow();
            assertThat(JsonPath.<String>read(conflict.getContentAsString(), "$.code")).isEqualTo("CLOSURE_CONFLICT");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM closures WHERE status='ACTIVE'", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_type='CLOSURE'", Long.class)).isEqualTo(1);
    }

    @Test void auditFailureRollsBackClosureAndReturnsSafeServerError() throws Exception {
        jdbc.execute("CREATE OR REPLACE FUNCTION fail_closure_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'private-audit-fixture'; END $$");
        jdbc.execute("CREATE TRIGGER fail_closure_audit BEFORE INSERT ON audit_logs FOR EACH ROW EXECUTE FUNCTION fail_closure_audit()");
        try {
            var result = mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(payload("2027-01-02T10:00:00+09:00", "2027-01-02T11:00:00+09:00")))
                    .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR")).andReturn();
            assertThat(result.getResponse().getContentAsString()).doesNotContain("private-audit-fixture");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM closures",Long.class)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs",Long.class)).isZero();
        } finally { jdbc.execute("DROP TRIGGER fail_closure_audit ON audit_logs"); jdbc.execute("DROP FUNCTION fail_closure_audit()"); }
    }
    @Test void lockTimeoutIs503AndDoesNotWrite() throws Exception {
        try (var held = dataSource.getConnection()) {
            held.setAutoCommit(false);
            try (var sql = held.prepareStatement("SELECT id FROM rooms WHERE id=? FOR UPDATE")) { sql.setLong(1,room); sql.executeQuery().close(); }
            mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(payload("2027-01-02T10:00:00+09:00", "2027-01-02T11:00:00+09:00")))
                    .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_TEMPORARILY_UNAVAILABLE"));
            held.rollback();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM closures",Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs",Long.class)).isZero();
    }

    @Test void availabilityClosesAndReopensAfterRelease() throws Exception {
        String path = "/api/v1/rooms/" + room + "/availability?date=2027-01-02";
        var before = mvc.perform(get(path)).andExpect(status().isOk()).andReturn();
        assertThat(JsonPath.<java.util.List<String>>read(before.getResponse().getContentAsString(), "$.slots[*].startAt")).contains("2027-01-02T01:00:00Z");
        String id = create("2027-01-02T10:00:00+09:00", "2027-01-02T11:00:00+09:00");
        var blocked = mvc.perform(get(path)).andExpect(status().isOk()).andReturn();
        assertThat(JsonPath.<java.util.List<String>>read(blocked.getResponse().getContentAsString(), "$.slots[*].startAt")).doesNotContain("2027-01-02T01:00:00Z", "2027-01-02T01:30:00Z");
        mvc.perform(delete("/api/v1/admin/closures/" + id).with(user(""+admin).roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        var reopened = mvc.perform(get(path)).andExpect(status().isOk()).andReturn();
        assertThat(JsonPath.<java.util.List<String>>read(reopened.getResponse().getContentAsString(), "$.slots[*].startAt")).contains("2027-01-02T01:00:00Z", "2027-01-02T01:30:00Z");
    }

    @Test void rejectsNonJsonWithoutChangingClosureOrAudit() throws Exception {
        mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf())
                .contentType(MediaType.TEXT_PLAIN).content(payload("2027-01-02T10:00:00+09:00", "2027-01-02T11:00:00+09:00")))
                .andExpect(status().isUnsupportedMediaType());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM closures",Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs",Long.class)).isZero();
    }

    @Test void shortPartialClosureBlocksOnlyOverlappingSlotAndReleaseRestoresIt() throws Exception {
        String path = "/api/v1/rooms/" + room + "/availability?date=2027-01-02";
        String id = create("2027-01-02T10:05:00+09:00", "2027-01-02T10:10:00+09:00");
        var blocked = mvc.perform(get(path)).andExpect(status().isOk()).andReturn();
        var slots = JsonPath.<java.util.List<String>>read(blocked.getResponse().getContentAsString(), "$.slots[*].startAt");
        assertThat(slots).doesNotContain("2027-01-02T01:00:00Z").contains("2027-01-02T01:30:00Z");
        mvc.perform(delete("/api/v1/admin/closures/"+id).with(user(""+admin).roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        var reopened = mvc.perform(get(path)).andExpect(status().isOk()).andReturn();
        assertThat(JsonPath.<java.util.List<String>>read(reopened.getResponse().getContentAsString(), "$.slots[*].startAt")).contains("2027-01-02T01:00:00Z");
    }

    @Test void acceptsLongerThanThirtyDaysAndRejectsSecondsAndNonFutureStart() throws Exception {
        create("2027-01-02T10:05:00+09:00", "2027-03-03T10:06:00+09:00");
        for (String body : java.util.List.of(
                payload("2027-01-02T10:05:01+09:00", "2027-01-02T10:06:00+09:00"),
                payload("2027-01-02T10:05:00+09:00", "2027-01-02T10:06:01+09:00"),
                payload("2027-01-01T09:00:00+09:00", "2027-01-01T09:01:00+09:00"),
                payload("2027-01-02T10:05:00+09:00", "2027-01-02T10:05:00+09:00"))) {
            mvc.perform(post("/api/v1/admin/closures").with(user(""+admin).roles("ADMIN")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM closures",Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_type='CLOSURE'",Long.class)).isEqualTo(1);
    }

}
