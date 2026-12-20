package com.studyroom.room.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.studyroom.room.locking.RoomWriteLock;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(RoomAdminApiTest.TestSecurity.class)
class RoomAdminApiTest {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", DB::getJdbcUrl);
        properties.add("spring.datasource.username", DB::getUsername);
        properties.add("spring.datasource.password", DB::getPassword);
    }

    /** A03 전의 테스트 전용 설정이다. 실제 앱 인증 구성으로 해석하지 않는다. */
    @TestConfiguration static class TestSecurity {
        @Bean @Order(0) SecurityFilterChain adminTestSecurity(HttpSecurity http) throws Exception {
            return http.securityMatcher("/api/v1/admin/rooms", "/api/v1/admin/rooms/**")
                    .authorizeHttpRequests(auth -> auth.anyRequest().hasRole("ADMIN"))
                    .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                    .build();
        }
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired RoomWriteLock roomLock;
    @Autowired PlatformTransactionManager transactions;
    long admin;
    @BeforeEach void setup() {
        jdbc.execute("TRUNCATE audit_logs,reservations,closures,rooms,members RESTART IDENTITY CASCADE");
        admin = jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES ('admin@example.test','test','관리자','ADMIN') RETURNING id", Long.class);
    }
    private org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.UserRequestPostProcessor admin() {
        return user(Long.toString(admin)).roles("ADMIN");
    }

    @Test void createsListsAndUpdatesWithStringIdsAndAuditedActor() throws Exception {
        var result = mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"테스트 룸\",\"location\":\"1층\",\"capacity\":4,\"status\":\"ACTIVE\",\"description\":\"설명\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").isString()).andReturn();
        assertThat(JsonPath.<java.util.Map<String, Object>>read(result.getResponse().getContentAsString(), "$"))
                .containsOnlyKeys("id", "name", "location", "capacity", "description", "status", "createdAt", "updatedAt");
        String id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/v1/admin/rooms").with(admin())).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id)).andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20)).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(patch("/api/v1/admin/rooms/{id}", id).with(admin()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"description\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.description").isEmpty());
        mvc.perform(patch("/api/v1/admin/rooms/{id}/status", id).with(admin()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVE"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE actor_id=? AND resource_id=?", Long.class, admin, Long.parseLong(id))).isEqualTo(3);
    }

    @Test void anonymousUserAndMissingCsrfAreBlockedByTestSecurity() throws Exception {
        mvc.perform(get("/api/v1/admin/rooms")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/rooms").with(user("2").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/rooms").with(admin()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class)).isZero();
    }

    @Test void unsupportedMediaTypesDoNotChangeRoomsOrAudit() throws Exception {
        long id = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES ('미디어 룸','1층',4,'ACTIVE') RETURNING id", Long.class);
        for (MediaType type : new MediaType[]{MediaType.TEXT_PLAIN, MediaType.APPLICATION_OCTET_STREAM}) {
            mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf()).contentType(type)
                    .content("{\"name\":\"새 룸\",\"location\":\"1층\",\"capacity\":4,\"status\":\"ACTIVE\"}"))
                    .andExpect(status().isUnsupportedMediaType());
            mvc.perform(patch("/api/v1/admin/rooms/{id}", id).with(admin()).with(csrf()).contentType(type)
                    .content("{\"capacity\":7}"))
                    .andExpect(status().isUnsupportedMediaType());
            mvc.perform(patch("/api/v1/admin/rooms/{id}/status", id).with(admin()).with(csrf()).contentType(type)
                    .content("{\"status\":\"INACTIVE\"}"))
                    .andExpect(status().isUnsupportedMediaType());
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT capacity FROM rooms WHERE id=?", Integer.class, id)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT status FROM rooms WHERE id=?", String.class, id)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isZero();
    }

    @Test void rawFractionalCapacityIsRejectedWithoutRounding() throws Exception {
        String payload = "{\"name\":\"정밀도 검증\",\"location\":\"1층\",\"capacity\":1.0000000000000001,\"status\":\"ACTIVE\"}";
        mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        long id = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES ('기존 룸','1층',4,'ACTIVE') RETURNING id", Long.class);
        mvc.perform(patch("/api/v1/admin/rooms/{id}", id).with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"capacity\":100.000000000000001}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(jdbc.queryForObject("SELECT capacity FROM rooms WHERE id=?", Integer.class, id)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isZero();
    }

    @Test void malformedNonObjectAndTrailingJsonAreValidationErrors() throws Exception {
        for (String body : new String[]{"null", "[]", "123", "{", "{} {}"}) {
            mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isZero();
    }

    @Test void duplicateNameIsConflictAndProblemDoesNotLeakDatabaseDetails() throws Exception {
        String body = "{\"name\":\"Study Room\",\"location\":\"1층\",\"capacity\":4,\"status\":\"INACTIVE\"}";
        mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        var response = mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"study room\",\"location\":\"1층\",\"capacity\":4,\"status\":\"ACTIVE\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_NAME_DUPLICATED"))
                .andExpect(jsonPath("$.type").value("about:blank")).andExpect(jsonPath("$.traceId").isNotEmpty()).andReturn();
        assertThat(response.getResponse().getContentAsString()).doesNotContain("rooms_normalized_name_unique", "org.postgresql", "Study Room");
        assertThat(JsonPath.<java.util.Map<String, Object>>read(response.getResponse().getContentAsString(), "$"))
                .containsKeys("type", "title", "status", "detail", "instance", "code", "message", "fieldErrors", "traceId");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class)).isEqualTo(1);
    }

    @Test void duplicateNameOnUpdateIsAlsoConflictAndPreservesExistingValue() throws Exception {
        jdbc.update("INSERT INTO rooms(name,location,capacity,status) VALUES ('첫 룸','1층',4,'INACTIVE')");
        long id = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES ('다른 룸','1층',4,'ACTIVE') RETURNING id", Long.class);
        mvc.perform(patch("/api/v1/admin/rooms/{id}", id).with(admin()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" 첫 룸 \"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_NAME_DUPLICATED"));
        assertThat(jdbc.queryForObject("SELECT name FROM rooms WHERE id=?", String.class, id)).isEqualTo("다른 룸");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isZero();
    }

    @Test void otherUniqueConstraintViolationsAreNotReportedAsDuplicateName() throws Exception {
        jdbc.update("INSERT INTO rooms(id,name,location,capacity,status) OVERRIDING SYSTEM VALUE VALUES (1,'기존 룸','1층',4,'ACTIVE')");
        mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"새로운 이름\",\"location\":\"1층\",\"capacity\":4,\"status\":\"ACTIVE\"}"))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rooms", Long.class)).isEqualTo(1);
    }

    @Test void keepsLargeRoomIdsAsStrings() throws Exception {
        jdbc.update("INSERT INTO rooms(id,name,location,capacity,status) OVERRIDING SYSTEM VALUE VALUES (9007199254740993,'큰 룸 ID','1층',4,'ACTIVE')");
        mvc.perform(get("/api/v1/admin/rooms").with(admin())).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("9007199254740993"));
        mvc.perform(patch("/api/v1/admin/rooms/9007199254740993/status").with(admin()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("9007199254740993"));
    }

    @Test void validationMissingRoomAndCapacityConflictsHaveContractCodes() throws Exception {
        for (String path : new String[]{"/api/v1/admin/rooms/0", "/api/v1/admin/rooms/01", "/api/v1/admin/rooms/9223372036854775808"}) {
            mvc.perform(patch(path).with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"capacity\":3}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        mvc.perform(patch("/api/v1/admin/rooms/999").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"capacity\":3}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
        mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(patch("/api/v1/admin/rooms/1").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(patch("/api/v1/admin/rooms/1").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(post("/api/v1/admin/rooms").with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"A\",\"location\":\"1층\",\"capacity\":4,\"status\":\"ACTIVE\",\"actorId\":999}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(get("/api/v1/admin/rooms?page=-1").with(admin())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/rooms?size=101").with(admin())).andExpect(status().isBadRequest());
        long id = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES ('정원 검증','1층',10,'ACTIVE') RETURNING id", Long.class);
        Instant now = Instant.now();
        jdbc.update("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES (?,?,?,?,8,'ACTIVE')",
                admin, id, now.plusSeconds(1800).atOffset(ZoneOffset.UTC), now.plusSeconds(3600).atOffset(ZoneOffset.UTC));
        mvc.perform(patch("/api/v1/admin/rooms/{id}", id).with(admin()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"capacity\":7}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROOM_CAPACITY_EXCEEDED"));
    }

    @Test void realDatabaseLockTimeoutIsTemporaryFailureWithoutPartialWrite() throws Exception {
        long id = jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES ('잠금 검사','1층',10,'ACTIVE') RETURNING id", Long.class);
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var held = new java.util.concurrent.CountDownLatch(1);
            var release = new java.util.concurrent.CountDownLatch(1);
            var holder = executor.submit(() -> new TransactionTemplate(transactions).execute(state -> {
                roomLock.lock(id);
                held.countDown();
                try { if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("대기 시간 초과"); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
                return null;
            }));
            try {
                assertThat(held.await(8, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                mvc.perform(patch("/api/v1/admin/rooms/{id}", id).with(admin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"capacity\":5}"))
                        .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_TEMPORARILY_UNAVAILABLE"));
            } finally { release.countDown(); holder.get(10, java.util.concurrent.TimeUnit.SECONDS); }
        }
        assertThat(jdbc.queryForObject("SELECT capacity FROM rooms WHERE id=?", Integer.class, id)).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Long.class)).isZero();
    }
}
