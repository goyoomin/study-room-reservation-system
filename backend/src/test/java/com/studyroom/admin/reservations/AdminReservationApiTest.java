package com.studyroom.admin.reservations;

import static org.assertj.core.api.Assertions.assertThat;
import com.jayway.jsonpath.JsonPath;
import com.studyroom.support.OutageEvidence;
import com.zaxxer.hikari.HikariDataSource;
import java.net.*;
import java.net.http.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(AdminReservationApiTest.TimeConfiguration.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AdminReservationApiTest {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", DB::getJdbcUrl); p.add("spring.datasource.username", DB::getUsername);
        p.add("spring.datasource.password", DB::getPassword); p.add("spring.datasource.hikari.connection-timeout", () -> "1000");
    }
    @TestConfiguration(proxyBeanMethods=false) static class TimeConfiguration {
        @Bean @Primary Clock testClock() { return Clock.fixed(Instant.parse("2027-01-04T15:30:00Z"), ZoneOffset.UTC); }
    }
    static final long ROOM=9007199254740993L, ID=9007199254741000L;
    static final String PATH="/api/v1/admin/reservations", PASSWORD="Admin-query-test-2027!";
    static String hash;
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired javax.sql.DataSource dataSource;
    @Autowired PasswordEncoder encoder;
    HttpClient admin;
    final List<HttpClient> clients=new ArrayList<>();
    @BeforeEach void data() throws Exception {
        jdbc.execute("TRUNCATE reservations,closures,audit_logs,members,rooms RESTART IDENTITY CASCADE");
        if(hash==null) hash=encoder.encode(PASSWORD);
        jdbc.update("INSERT INTO members(email,password_hash,name,role) VALUES ('admin@example.test',?,'가상운영자','ADMIN')",hash);
        jdbc.update("INSERT INTO rooms(id,name,location,capacity,status) OVERRIDING SYSTEM VALUE VALUES (?,'가상룸','2층',6,'ACTIVE'),(2,'비활성룸','3층',4,'INACTIVE')",ROOM);
        admin=login("admin@example.test");
        reservation(ID,ROOM,"2027-01-04T23:00:00+09:00","2027-01-05T00:00:00+09:00","ACTIVE",0);
        reservation(ID+1,ROOM,"2027-01-05T00:00:00+09:00","2027-01-05T01:00:00+09:00","ACTIVE",1);
        reservation(ID+2,ROOM,"2027-01-11T23:00:00+09:00","2027-01-12T00:00:00+09:00","ACTIVE",2);
        reservation(ID+3,ROOM,"2027-01-12T00:00:00+09:00","2027-01-12T01:00:00+09:00","ACTIVE",3);
        reservation(ID+4,2,"2027-01-04T23:30:00+09:00","2027-01-05T00:30:00+09:00","ACTIVE",4);
        reservation(ID+5,ROOM,"2027-01-05T00:00:00+09:00","2027-01-05T01:00:00+09:00","CANCELLED",5);
    }
    @AfterEach void close() { clients.forEach(HttpClient::close); }
    @Test void defaultSeoulSevenDatesUseRealOverlapAndExcludeBoundaryContacts() throws Exception {
        var r=get(admin,""); assertThat(r.statusCode()).isEqualTo(200);
        assertThat(ids(r)).containsExactly("9007199254741004","9007199254741001","9007199254741005","9007199254741002");
        assertThat(JsonPath.<Integer>read(r.body(),"$.totalElements")).isEqualTo(4);
        assertThat(JsonPath.<Integer>read(r.body(),"$.size")).isEqualTo(20);
        assertThat(r.headers().firstValue("Cache-Control")).contains("no-store");
    }
    @Test void contractContainsOnlyDocumentedStringIdsAndNoEmailOrSecurityData() throws Exception {
        var r=get(admin,""); assertThat(r.statusCode()).isEqualTo(200);
        var rows=JsonPath.<List<Map<String,Object>>>read(r.body(),"$.content");
        assertThat(rows.getFirst()).containsOnlyKeys("id","memberId","roomId","roomName","memberName","startAt","endAt","attendeeCount","status","createdAt","updatedAt","cancelledAt","cancelledBy");
        assertThat(rows.getFirst().get("memberId")).isInstanceOf(String.class);
        assertThat(rows.getFirst().get("roomId")).isEqualTo("2");
        assertThat(r.body()).doesNotContain("example.test","password","securityVersion","JSESSIONID");
        assertThat(JsonPath.<Object>read(r.body(),"$.content[2].cancelledBy")).isEqualTo("7");
    }
    @Test void roomAndStatusFiltersCombineAndUnknownRoomIsEmpty() throws Exception {
        var r=get(admin,"?roomId="+ROOM+"&status=CANCELLED");
        assertThat(r.statusCode()).isEqualTo(200);assertThat(ids(r)).containsExactly("9007199254741005");
        r=get(admin,"?roomId=9223372036854775807");assertThat(r.statusCode()).isEqualTo(200);
        assertThat(ids(r)).isEmpty();assertThat(JsonPath.<Integer>read(r.body(),"$.totalElements")).isZero();
        r=get(admin,"?roomId=2"); assertThat(ids(r)).containsExactly("9007199254741004");
    }
    @Test void allSortsUseIdInSameDirectionAndPagesDoNotRepeatTies() throws Exception {
        assertThat(ids(get(admin,"?sort=startAt,desc"))).containsExactly("9007199254741002","9007199254741005","9007199254741001","9007199254741004");
        assertThat(ids(get(admin,"?sort=createdAt,desc"))).containsExactly("9007199254741005","9007199254741004","9007199254741002","9007199254741001");
        assertThat(ids(get(admin,"?size=1&page=1"))).containsExactly("9007199254741001");
        assertThat(ids(get(admin,"?size=1&page=2"))).containsExactly("9007199254741005");
        jdbc.update("UPDATE reservations SET created_at='2027-01-01T00:00:00Z'");
        assertThat(ids(get(admin,"?sort=createdAt,desc"))).containsExactly("9007199254741005","9007199254741004","9007199254741002","9007199254741001");
    }
    @Test void hugePageReturnsEmptyContentButRetainsCorrectTotalWithoutOffsetOverflow() throws Exception {
        var r=get(admin,"?page=2147483647&size=100");assertThat(r.statusCode()).isEqualTo(200);
        assertThat(ids(r)).isEmpty();assertThat(JsonPath.<Integer>read(r.body(),"$.totalElements")).isEqualTo(4);
        assertThat(JsonPath.<Integer>read(r.body(),"$.page")).isEqualTo(Integer.MAX_VALUE);
    }
    @Test void inclusiveNinetyDaysAndDatesOutsideBookingWindowAreAllowed() throws Exception {
        assertThat(get(admin,"?startDate=2027-01-01&endDate=2027-03-31").statusCode()).isEqualTo(200);
        var r=get(admin,"?startDate=2027-01-12&endDate=2027-01-12");
        assertThat(ids(r)).containsExactly("9007199254741003");
        assertThat(get(admin,"?startDate=2026-01-01&endDate=2026-01-02").statusCode()).isEqualTo(200);
    }
    @Test void readsCurrentRenamedRoomAndPreservesInactiveAndCancelledRecords() throws Exception {
        jdbc.update("UPDATE rooms SET name=repeat('W',50),status='INACTIVE' WHERE id=?",ROOM);
        var r=get(admin,"?roomId="+ROOM);assertThat(r.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(r.body(),"$.content[*].roomName")).containsOnly("W".repeat(50));
        assertThat(ids(r)).hasSize(3);assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations",Integer.class)).isEqualTo(6);
    }
    @ParameterizedTest @ValueSource(strings={"startDate=2027-01-05","endDate=2027-01-05","startDate=2027-02-30&endDate=2027-03-01","startDate=2027-1-05&endDate=2027-01-06","startDate=2027-01-06&endDate=2027-01-05","startDate=2027-01-01&endDate=2027-04-01","startDate=0000-01-01&endDate=0000-01-02","startDate=&endDate=","page=-1","page=1.0","page=2147483648","size=0","size=101","size=","roomId=0","roomId=01","roomId=9223372036854775808","roomId=","status=active","status=RELEASED","status=","sort=id,asc","sort=startAt,asc;DROP","sort=","page=0&page=1","status=ACTIVE&status=CANCELLED","memberId=1"})
    void malformedOrAmbiguousQueryIs400(String query) throws Exception { problem(get(admin,"?"+query),400,"VALIDATION_ERROR"); }
    @Test void anonymous401User403AndRevokedAdmin401WithoutData() throws Exception {
        var anon=client();problem(get(anon,""),401,"AUTHENTICATION_REQUIRED");
        jdbc.update("INSERT INTO members(email,password_hash,name,role) VALUES ('user@example.test',?,'가상회원','USER')",hash);
        problem(get(login("user@example.test"),""),403,"ACCESS_DENIED");
        jdbc.update("UPDATE members SET role='USER',security_version=security_version+1 WHERE id=1");
        problem(get(admin,""),401,"AUTHENTICATION_REQUIRED");
    }
    @Test void unexpectedSqlFailureIsSafe500RatherThanEmptySuccess() throws Exception {
        jdbc.execute("ALTER TABLE reservations RENAME TO reservations_unavailable");
        try { problem(get(admin,""),500,"INTERNAL_SERVER_ERROR"); }
        finally {jdbc.execute("ALTER TABLE reservations_unavailable RENAME TO reservations");}
    }
    @Test @Order(Integer.MAX_VALUE) void realDatabaseOutageIs503WithoutLeakingQueryOrNames() throws Exception {
        Path report = Path.of("build/test-results/outage-http.jsonl");
        Files.deleteIfExists(report);
        DB.stop();
        assertThat(DB.isRunning()).isFalse();
        var stopped = get(admin, "");
        OutageEvidence.record(report, "stopped", stopped.statusCode(), stopped.body());
        dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean().softEvictConnections();
        var evicted = get(admin, "");
        OutageEvidence.record(report, "evicted", evicted.statusCode(), evicted.body());
        problem(stopped,503,"SERVICE_TEMPORARILY_UNAVAILABLE");
        problem(evicted,503,"SERVICE_TEMPORARILY_UNAVAILABLE");
    }
    void reservation(long id,long room,String start,String end,String status,int created) {
        long member=jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES (?,?,'가상예약자','USER') RETURNING id",Long.class,"fake"+id+"@example.test",hash);
        jdbc.update("INSERT INTO reservations(id,member_id,room_id,start_at,end_at,attendee_count,status,created_at,cancelled_at,cancelled_by) OVERRIDING SYSTEM VALUE VALUES (?,?,?,?,?,2,?,?,?,?)",id,member,room,OffsetDateTime.parse(start),OffsetDateTime.parse(end),status,OffsetDateTime.parse("2027-01-01T00:00:00Z").plusHours(created),status.equals("CANCELLED")?OffsetDateTime.parse("2027-01-02T00:00:00Z"):null,status.equals("CANCELLED")?member:null);
    }
    HttpClient client() {var c=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();clients.add(c);return c;}
    HttpClient login(String email) throws Exception {
        var c=client();var csrf=getPath(c,"/api/v1/auth/csrf");String token=JsonPath.read(csrf.body(),"$.token");
        var req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1/auth/login")).header("Content-Type","application/json").header("X-CSRF-TOKEN",token).POST(HttpRequest.BodyPublishers.ofString("{\"email\":\""+email+"\",\"password\":\""+PASSWORD+"\"}")).build();
        assertThat(c.send(req,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);return c;
    }
    HttpResponse<String> get(HttpClient c,String q) throws Exception {return getPath(c,PATH+q);}
    HttpResponse<String> getPath(HttpClient c,String p) throws Exception {return c.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+p)).timeout(Duration.ofSeconds(10)).GET().build(),HttpResponse.BodyHandlers.ofString());}
    List<String> ids(HttpResponse<String> r) {return JsonPath.read(r.body(),"$.content[*].id");}
    void problem(HttpResponse<String> r,int status,String code) {
        assertThat(r.statusCode()).isEqualTo(status);assertThat(JsonPath.<String>read(r.body(),"$.code")).isEqualTo(code);
        assertThat(JsonPath.<String>read(r.body(),"$.type")).isEqualTo("about:blank");
        assertThat(JsonPath.<String>read(r.body(),"$.instance")).isEqualTo(PATH);
        assertThat(JsonPath.<String>read(r.body(),"$.traceId")).isNotBlank();
        assertThat(JsonPath.<Map<String,Object>>read(r.body(),"$")).containsOnlyKeys("type","title","status","detail","instance","code","message","fieldErrors","traceId");
        assertThat(r.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(r.body()).doesNotContain("example.test","ガ","password_hash","SELECT ","reservations_unavailable",PASSWORD);
    }
}
