package com.studyroom.room.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.studyroom.common.config.BookingPolicy;
import com.studyroom.room.Room;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RoomQueryIntegrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired BookingPolicy policy;
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    @BeforeEach void clearRooms() { jdbc.update("DELETE FROM rooms"); }

    @Test void listsOnlyActiveRoomsWithStablePagingAndStringIds() throws Exception {
        long first = insert("가상 A", "ACTIVE");
        insert("비활성", "INACTIVE");
        long second = insert("가상 B", "ACTIVE");
        var page1 = get("/api/v1/rooms?page=0&size=1");
        assertThat(page1.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(page1.body(), "$.content[0].id")).isEqualTo(Long.toString(first));
        assertThat(JsonPath.<Integer>read(page1.body(), "$.totalElements")).isEqualTo(2);
        assertThat(JsonPath.<String>read(page1.body(), "$.content[0].status")).isEqualTo("ACTIVE");
        var page2 = get("/api/v1/rooms?page=1&size=1");
        assertThat(JsonPath.<String>read(page2.body(), "$.content[0].id")).isEqualTo(Long.toString(second));
        assertThat(JsonPath.<Integer>read(page2.body(), "$.page")).isEqualTo(1);
        assertThat(JsonPath.<java.util.List<?>>read(get("/api/v1/rooms?page=2&size=1").body(), "$.content")).isEmpty();
    }

    @Test void emptyListUsesContractDefaults() throws Exception {
        var response = get("/api/v1/rooms");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<java.util.List<?>>read(response.body(), "$.content")).isEmpty();
        assertThat(JsonPath.<Integer>read(response.body(), "$.page")).isZero();
        assertThat(JsonPath.<Integer>read(response.body(), "$.size")).isEqualTo(20);
        assertThat(JsonPath.<Integer>read(response.body(), "$.totalElements")).isZero();
    }

    @Test void veryLargeValidPageReturnsEmptyWithoutOverflow() throws Exception {
        insert("가상 룸", "ACTIVE");
        var response = get("/api/v1/rooms?page=2147483647&size=100");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<java.util.List<?>>read(response.body(), "$.content")).isEmpty();
        assertThat(JsonPath.<Integer>read(response.body(), "$.totalElements")).isEqualTo(1);
    }

    @Test void largeOffsetQuerySupportsPostgresLongOffset() {
        insert("가상 룸", "ACTIVE");
        var simulatedCount = mock(RoomQueryRepository.class);
        when(simulatedCount.countByStatus(Room.Status.ACTIVE)).thenReturn(3_000_000_000L);
        var service = new RoomQueryService(simulatedCount, policy, Clock.systemUTC(), jdbc);
        var result = service.list(21_474_837, 100);
        assertThat(result.totalElements()).isEqualTo(3_000_000_000L);
        assertThat(result.content()).isEmpty();
    }

    @Test void activeDetailIncludesPolicyAndOffsetTimestamps() throws Exception {
        long id = insert("가상 룸", "ACTIVE");
        var response = get("/api/v1/rooms/" + id);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(response.body(), "$.id")).isEqualTo(Long.toString(id));
        assertThat(JsonPath.<String>read(response.body(), "$.bookingPolicy.timezone")).isEqualTo("Asia/Seoul");
        assertThat(JsonPath.<String>read(response.body(), "$.bookingPolicy.businessOpen")).isEqualTo("09:00");
        assertThat(JsonPath.<Integer>read(response.body(), "$.bookingPolicy.maxReservationMinutes")).isEqualTo(180);
        assertThat(Instant.parse(JsonPath.<String>read(response.body(), "$.serverNow"))).isNotNull();
        assertThat(Instant.parse(JsonPath.<String>read(response.body(), "$.createdAt"))).isNotNull();
        assertThat(response.body()).contains("\"description\":null");
    }

    @Test void preservesIdsBeyondJavascriptIntegerPrecision() throws Exception {
        jdbc.update("INSERT INTO rooms(id,name,location,capacity,status) OVERRIDING SYSTEM VALUE "
                + "VALUES (9007199254740993,'큰 식별자','1층',4,'ACTIVE')");
        var response = get("/api/v1/rooms/9007199254740993");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(response.body(), "$.id")).isEqualTo("9007199254740993");
    }

    @Test void missingInactiveAndInvalidRequestsUseSafeProblems() throws Exception {
        long inactive = insert("숨긴 룸", "INACTIVE");
        for (String path : new String[]{"/api/v1/rooms/" + inactive, "/api/v1/rooms/999999999"}) {
            var response = get(path);
            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(JsonPath.<String>read(response.body(), "$.code")).isEqualTo("ROOM_NOT_FOUND");
            assertProblemShape(response, 404);
            assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        }
        for (String path : new String[]{"/api/v1/rooms/0", "/api/v1/rooms/01", "/api/v1/rooms/9223372036854775808",
                "/api/v1/rooms?page=-1", "/api/v1/rooms?page=", "/api/v1/rooms?size=0", "/api/v1/rooms?size=101"}) {
            var response = get(path);
            assertThat(response.statusCode()).as(path).isEqualTo(400);
            assertThat(JsonPath.<String>read(response.body(), "$.code")).isEqualTo("VALIDATION_ERROR");
            assertProblemShape(response, 400);
            assertThat(response.body()).doesNotContain("SELECT", "Exception", "org.springframework");
        }
    }

    @Test void openingRoomReadsDoesNotOpenOtherOperations() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/rooms"))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/admin/rooms").statusCode()).isEqualTo(401);
        assertThat(get("/api/v1/admin/reservations").statusCode()).isEqualTo(401);
    }

    @Test @Order(Integer.MAX_VALUE) void databaseOutageUsesSafeTemporaryError() throws Exception {
        POSTGRES.stop();
        var response = get("/api/v1/rooms");
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(JsonPath.<String>read(response.body(), "$.code")).isEqualTo("SERVICE_TEMPORARILY_UNAVAILABLE");
        assertProblemShape(response, 503);
        assertThat(response.body()).doesNotContain("jdbc:", "Exception", "password");
    }

    private long insert(String name, String status) {
        return jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES (?, '1층', 4, ?) RETURNING id", Long.class, name, status);
    }
    private void assertProblemShape(HttpResponse<String> response, int status) {
        assertThat(JsonPath.<String>read(response.body(), "$.type")).isEqualTo("about:blank");
        assertThat(JsonPath.<String>read(response.body(), "$.title")).isNotBlank();
        assertThat(JsonPath.<Integer>read(response.body(), "$.status")).isEqualTo(status);
        assertThat(JsonPath.<String>read(response.body(), "$.detail")).isNotBlank();
        assertThat(JsonPath.<String>read(response.body(), "$.instance")).startsWith("/api/v1/rooms");
        assertThat(JsonPath.<String>read(response.body(), "$.message")).isNotBlank();
        assertThat(JsonPath.<java.util.List<?>>read(response.body(), "$.fieldErrors")).isEmpty();
        assertThat(JsonPath.<String>read(response.body(), "$.traceId")).isNotBlank();
    }
    private HttpResponse<String> get(String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10)).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
