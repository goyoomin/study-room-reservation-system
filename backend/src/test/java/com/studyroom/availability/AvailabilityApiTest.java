package com.studyroom.availability;

import static org.assertj.core.api.Assertions.assertThat;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(AvailabilityApiTest.FixedClock.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AvailabilityApiTest {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @TestConfiguration(proxyBeanMethods = false) static class FixedClock {
        @Bean @Primary Clock testClock() { return Clock.fixed(Instant.parse("2027-01-05T00:00:00Z"), ZoneOffset.UTC); }
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    final HttpClient http = HttpClient.newHttpClient();
    static final String ROOM = "9007199254740993";
    static final String PATH = "/api/v1/rooms/" + ROOM + "/availability";
    @BeforeEach void data() {
        jdbc.execute("TRUNCATE audit_logs,reservations,closures,rooms,members RESTART IDENTITY CASCADE");
        jdbc.update("INSERT INTO rooms(id,name,location,capacity,status) OVERRIDING SYSTEM VALUE VALUES (?, '가용룸','2층',6,'ACTIVE')", Long.parseLong(ROOM));
        jdbc.update("INSERT INTO members(email,password_hash,name,role) VALUES ('fake@example.test','fake-hash','가상회원','ADMIN')");
    }
    @Test void anonymousReadsOnlyAvailableSlotsAndCommonPolicyWithExactStringId() throws Exception {
        jdbc.update("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES (1,?,'2027-01-05T10:00+09','2027-01-05T11:00+09',2,'ACTIVE')", Long.parseLong(ROOM));
        jdbc.update("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES (?,1,'2027-01-05T12:00+09','2027-01-05T13:00+09','가상 점검','ACTIVE')", Long.parseLong(ROOM));
        var response = get(PATH + "?date=2027-01-05");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(response.body(), "$.roomId")).isEqualTo(ROOM);
        assertThat(JsonPath.<String>read(response.body(), "$.serverNow")).isEqualTo("2027-01-05T00:00:00Z");
        assertThat(JsonPath.<String>read(response.body(), "$.bookingPolicy.businessOpen")).isEqualTo("09:00");
        assertThat(JsonPath.<Integer>read(response.body(), "$.bookingPolicy.bookingWindowDays")).isEqualTo(14);
        assertThat(JsonPath.<List<?>>read(response.body(), "$.slots")).hasSize(21);
        assertThat(JsonPath.<List<String>>read(response.body(), "$.slots[*].startAt"))
                .contains("2027-01-05T00:30:00Z", "2027-01-05T02:00:00Z", "2027-01-05T04:00:00Z")
                .doesNotContain("2027-01-05T00:00:00Z", "2027-01-05T01:00:00Z", "2027-01-05T03:00:00Z");
        assertThat(response.body()).doesNotContain("fake@example", "가상회원", "memberId", "password", "reservationId", "reason");
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    }
    @Test void cancellationAndReleaseRestoreThePublicAvailability() throws Exception {
        jdbc.update("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES (1,?,'2027-01-06T10:00+09','2027-01-06T11:00+09',2,'ACTIVE')", Long.parseLong(ROOM));
        jdbc.update("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES (?,1,'2027-01-06T12:00+09','2027-01-06T13:00+09','점검','ACTIVE')", Long.parseLong(ROOM));
        assertThat(JsonPath.<List<?>>read(get(PATH+"?date=2027-01-06").body(), "$.slots")).hasSize(22);
        jdbc.update("UPDATE reservations SET status='CANCELLED',cancelled_at=now(),cancelled_by=member_id");
        jdbc.update("UPDATE closures SET status='RELEASED',released_at=now(),released_by=created_by");
        assertThat(JsonPath.<List<?>>read(get(PATH+"?date=2027-01-06").body(), "$.slots")).hasSize(26);
    }
    @Test void fullDayClosureProducesAnEmptyList() throws Exception {
        jdbc.update("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES (?,1,'2027-01-04T20:00+09','2027-01-06T08:00+09','다일 점검','ACTIVE')", Long.parseLong(ROOM));
        var response=get(PATH+"?date=2027-01-05");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<List<?>>read(response.body(), "$.slots")).isEmpty();
    }
    @Test void inactiveAndMissingRoomsUseTheSameNotFoundContract() throws Exception {
        jdbc.update("UPDATE rooms SET status='INACTIVE'");
        problem(get(PATH+"?date=2027-01-05"),404,"ROOM_NOT_FOUND");
        problem(get("/api/v1/rooms/999/availability?date=2027-01-05"),404,"ROOM_NOT_FOUND");
    }
    @ParameterizedTest @ValueSource(strings={"", "?date=", "?date=2027-1-05", "?date=2027-02-30", "?date=bad", "?date=2027-01-05T09:00:00"})
    void invalidDateFormatsAreBadRequests(String query) throws Exception { problem(get(PATH+query),400,"VALIDATION_ERROR"); }
    @ParameterizedTest @ValueSource(strings={"0","-1","01","abc","9223372036854775808"})
    void invalidIdsAreBadRequests(String id) throws Exception { problem(get("/api/v1/rooms/"+id+"/availability?date=2027-01-05"),400,"VALIDATION_ERROR"); }
    @ParameterizedTest @ValueSource(strings={"2027-01-04","2027-01-19"})
    void datesOutsideTheWindowAreDomainErrors(String date) throws Exception { problem(get(PATH+"?date="+date),400,"INVALID_RESERVATION_TIME"); }
    @Test void lastIncludedDateIsAllowed() throws Exception { assertThat(get(PATH+"?date=2027-01-18").statusCode()).isEqualTo(200); }
    @Test @Order(Integer.MAX_VALUE) void realDatabaseOutageIs503WithoutInternalDetails() throws Exception {
        POSTGRES.stop(); problem(get(PATH+"?date=2027-01-05"),503,"SERVICE_TEMPORARILY_UNAVAILABLE");
    }
    private HttpResponse<String> get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).GET()
                .header("Accept","application/json").timeout(java.time.Duration.ofSeconds(10)).build(),HttpResponse.BodyHandlers.ofString());
    }
    private void problem(HttpResponse<String> response,int status,String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(JsonPath.<String>read(response.body(),"$.code")).isEqualTo(code);
        assertThat(JsonPath.<String>read(response.body(),"$.traceId")).isNotBlank();
        assertThat(JsonPath.<String>read(response.body(),"$.instance")).doesNotContain("?");
        assertThat(response.body()).doesNotContain("jdbc:","Exception","SELECT ","password_hash");
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    }
}
