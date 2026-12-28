package com.studyroom.reservation.extend;

import static org.assertj.core.api.Assertions.assertThat;
import java.net.*;
import java.net.http.*;
import java.sql.Connection;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(ReservationExtensionApiTest.TimeConfig.class)
class ReservationExtensionApiTest {
    @Container static final PostgreSQLContainer DB=new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",DB::getJdbcUrl);r.add("spring.datasource.username",DB::getUsername);r.add("spring.datasource.password",DB::getPassword);
    }
    static final Instant NOW=t("2027-01-05T09:00+09:00");
    static final String PASSWORD="Extension-test-2027!";
    static String hash;
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired TestClock clock;
    @Autowired DataSource dataSource;
    final JsonMapper json=JsonMapper.builder().build();
    final List<HttpClient> clients=new ArrayList<>();
    @BeforeEach void reset() {
        clock.now.set(NOW);if(hash==null)hash=encoder.encode(PASSWORD);
        jdbc.execute("TRUNCATE audit_logs,reservations,closures,rooms,members RESTART IDENTITY CASCADE");
    }
    @AfterEach void cleanup() {
        jdbc.execute("DROP TRIGGER IF EXISTS extension_test_guard ON audit_logs");
        jdbc.execute("DROP TRIGGER IF EXISTS extension_test_guard ON reservations");
        jdbc.execute("DROP FUNCTION IF EXISTS extension_test_guard()");
        clients.forEach(HttpClient::close);
    }
    @Test void extendsThreeHoursToFourAndPublishesPreservedOriginalInAllPersonalResponses() throws Exception {
        var a=actor("USER");long room=room(),id=book(a,room,"09:00","12:00");
        var r=extend(a,id,"13:00");assertThat(r.statusCode()).isEqualTo(200);
        assertThat(text(r,"id")).isEqualTo(Long.toString(id));assertThat(text(r,"memberId")).isEqualTo(Long.toString(a.id));
        assertThat(Instant.parse(text(r,"originalEndAt"))).isEqualTo(at("12:00"));assertThat(Instant.parse(text(r,"endAt"))).isEqualTo(at("13:00"));
        assertThat(r.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(r.body()).doesNotContain("password","email","session","securityVersion");
        assertThat(Instant.parse(text(call(a,"GET","/api/v1/reservations/"+id,null,true),"originalEndAt"))).isEqualTo(at("12:00"));
        var list=body(call(a,"GET","/api/v1/reservations/me",null,true));assertThat(list.path("content").get(0).path("originalEndAt").stringValue()).isEqualTo(text(r,"originalEndAt"));
        assertThat(jdbc.queryForObject("SELECT changes->>'previousEndAt' FROM audit_logs WHERE action='RESERVATION_EXTENDED'",String.class)).isEqualTo(at("12:00").toString());
        assertThat(audits()).isEqualTo(1);assertNoOverlap();
    }
    @Test void creationAndUnextendedDetailExposeTheEffectiveOriginalWithoutBackfillingStorage() throws Exception {
        var a=actor("USER");long room=room();
        var r=call(a,"POST","/api/v1/reservations",Map.of("roomId",Long.toString(room),"startAt",at("10:00").toString(),"endAt",at("11:00").toString(),"attendeeCount",2),true);
        assertThat(r.statusCode()).isEqualTo(201);assertThat(text(r,"originalEndAt")).isEqualTo(text(r,"endAt"));
        assertThat(jdbc.queryForObject("SELECT original_end_at IS NULL FROM reservations",Boolean.class)).isTrue();
    }
    @Test void countsThirtyPlusThirtyCumulativelyAndCannotResetTheAllowance() throws Exception {
        var a=actor("USER");long id=book(a,room(),"10:00","11:00");
        assertThat(extend(a,id,"11:30").statusCode()).isEqualTo(200);assertThat(extend(a,id,"12:00").statusCode()).isEqualTo(200);
        problem(extend(a,id,"12:30"),400,"INVALID_RESERVATION_EXTENSION");
        assertThat(end(id)).isEqualTo(at("12:00"));assertThat(audits()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT original_end_at FROM reservations WHERE id=?",OffsetDateTime.class,id).toInstant()).isEqualTo(at("11:00"));
    }
    @Test void repeatedAbsoluteEndIsIdempotentAfterDeadlineAndRoomDeactivation() throws Exception {
        var a=actor("USER");long room=room(),id=book(a,room,"10:00","11:00");
        var first=extend(a,id,"12:00");assertThat(first.statusCode()).isEqualTo(200);
        clock.now.set(at("11:45"));jdbc.update("UPDATE rooms SET status='INACTIVE' WHERE id=?",room);
        var again=extend(a,id,"12:00");assertThat(again.statusCode()).isEqualTo(200);
        assertThat(text(again,"updatedAt")).isEqualTo(text(first,"updatedAt"));assertThat(audits()).isEqualTo(1);
        problem(extend(a,id,"12:30"),409,"ROOM_INACTIVE");
    }
    @Test void rechecksExactDeadlineAndInactiveOrCancelledState() throws Exception {
        var a=actor("USER");long room=room(),id=book(a,room,"10:00","11:00");
        clock.now.set(at("10:30").plusNanos(1));problem(extend(a,id,"11:30"),409,"RESERVATION_EXTENSION_UNAVAILABLE");
        clock.now.set(at("10:30"));assertThat(extend(a,id,"11:30").statusCode()).isEqualTo(200);
        jdbc.update("UPDATE reservations SET status='CANCELLED',cancelled_at=?,cancelled_by=member_id WHERE id=?",NOW.atOffset(ZoneOffset.UTC),id);
        problem(extend(a,id,"11:30"),409,"RESERVATION_EXTENSION_UNAVAILABLE");assertThat(audits()).isEqualTo(1);
    }
    @ParameterizedTest @ValueSource(strings={"10:30","11:00","11:15","12:30","22:30"})
    void rejectsShorteningNoOpOffSlotAndExcessWithoutWrites(String requested) throws Exception {
        var a=actor("USER");long id=book(a,room(),"10:00","11:00");
        problem(extend(a,id,requested),400,"INVALID_RESERVATION_EXTENSION");assertThat(end(id)).isEqualTo(at("11:00"));assertThat(audits()).isZero();
    }
    @ParameterizedTest @ValueSource(strings={"{}","null","[]","{\"endAt\":1}","{\"endAt\":null}","{\"endAt\":\"2027-01-05T12:00:00\"}","{\"endAt\":\"2027-01-05T12:00+09:00\",\"originalEndAt\":\"2027-01-05T11:30+09:00\"}"})
    void rejectsMalformedAndForgedOriginalInput(String raw) throws Exception {
        var a=actor("USER");long id=book(a,room(),"10:00","11:00");problem(raw(a,"PATCH",path(id),raw,true),400,"VALIDATION_ERROR");assertThat(audits()).isZero();
    }
    @Test void requiresAuthenticationCsrfAndOwnershipEvenForAdmin() throws Exception {
        var a=actor("USER");var other=actor("ADMIN");long id=book(a,room(),"10:00","11:00");
        HttpClient anon=client();var token=body(raw(new Actor(0,anon,null),"GET","/api/v1/auth/csrf",null,false)).path("token").stringValue();
        problem(extend(new Actor(0,anon,token),id,"12:00"),401,"AUTHENTICATION_REQUIRED");
        problem(call(a,"PATCH",path(id),Map.of("endAt",at("12:00").toString()),false),403,"CSRF_INVALID");
        problem(extend(other,id,"12:00"),404,"RESERVATION_NOT_FOUND");problem(extend(other,999999,"12:00"),404,"RESERVATION_NOT_FOUND");
        for(String invalid:List.of("0","01","9223372036854775808","letters"))problem(call(a,"PATCH","/api/v1/reservations/"+invalid+"/extension",Map.of("endAt",at("12:00").toString()),true),400,"VALIDATION_ERROR");
        assertThat(audits()).isZero();
    }
    @Test void blocksRoomMemberAndMinuteClosureButAllowsAdjacentAndReleasedIntervals() throws Exception {
        var a=actor("USER");var b=actor("USER");long one=room(),two=room(),id=book(a,one,"10:00","11:00");
        long conflict=book(b,one,"11:00","12:00");problem(extend(a,id,"12:00"),409,"RESERVATION_CONFLICT");cancelFixture(conflict);
        long memberConflict=book(a,two,"11:30","12:30");problem(extend(a,id,"12:00"),409,"MEMBER_RESERVATION_CONFLICT");cancelFixture(memberConflict);
        jdbc.update("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES (?,?,?::timestamptz,?::timestamptz,'가상 점검','ACTIVE')",one,b.id,"2027-01-05T11:05+09:00","2027-01-05T11:06+09:00");
        problem(extend(a,id,"12:00"),409,"RESERVATION_CONFLICT");jdbc.update("UPDATE closures SET status='RELEASED',released_at=?,released_by=created_by",NOW.atOffset(ZoneOffset.UTC));
        book(b,one,"12:00","13:00");assertThat(extend(a,id,"12:00").statusCode()).isEqualTo(200);assertThat(audits()).isEqualTo(1);assertNoOverlap();
    }
    @Test void auditFailureRollsBackEndOriginalAndUpdatedAtWithoutLeakingSql() throws Exception {
        var a=actor("USER");long id=book(a,room(),"10:00","11:00");
        jdbc.execute("CREATE FUNCTION extension_test_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action='RESERVATION_EXTENDED' THEN RAISE EXCEPTION 'private-extension-sql-fixture'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER extension_test_guard BEFORE INSERT ON audit_logs FOR EACH ROW EXECUTE FUNCTION extension_test_guard()");
        var r=extend(a,id,"12:00");problem(r,500,"INTERNAL_SERVER_ERROR");assertThat(r.body()).doesNotContain("private-extension-sql-fixture","extension_test_guard");assertThat(end(id)).isEqualTo(at("11:00"));
        assertThat(jdbc.queryForObject("SELECT original_end_at IS NULL AND updated_at=? FROM reservations WHERE id=?",Boolean.class,NOW.atOffset(ZoneOffset.UTC),id)).isTrue();assertThat(audits()).isZero();
    }
    @Test void lockTimeoutIs503AndClockIsRecheckedAfterWaiting() throws Exception {
        var a=actor("USER");long r=room(),id=book(a,r,"10:00","11:00");
        try(var c=dataSource.getConnection()) { hold(c,"rooms",r);problem(extend(a,id,"12:00"),503,"SERVICE_TEMPORARILY_UNAVAILABLE");c.rollback(); }
        var pool=Executors.newSingleThreadExecutor();
        try(var c=dataSource.getConnection()) {
            try {hold(c,"rooms",r);var pending=pool.submit(()->extend(a,id,"12:00"));awaitBlocked(1);clock.now.set(at("10:30").plusNanos(1));c.commit();problem(pending.get(15,TimeUnit.SECONDS),409,"RESERVATION_EXTENSION_UNAVAILABLE");}
            finally {c.rollback();pool.shutdownNow();pool.close();}
        }
        assertThat(end(id)).isEqualTo(at("11:00"));assertThat(audits()).isZero();
    }
    @ParameterizedTest @ValueSource(strings={"room","member","closure","cancel"})
    void realConcurrentWritesUseCommonLocksAndKeepFinalIntegrity(String kind) throws Exception {
        var a=actor("USER");var b=actor("ADMIN");long r=room(),other=room(),id=book(a,r,"10:00","11:00");
        Callable<HttpResponse<String>> second=switch(kind) {
            case "member" -> ()->call(a,"POST","/api/v1/reservations",Map.of("roomId",Long.toString(other),"startAt",at("11:00").toString(),"endAt",at("12:00").toString(),"attendeeCount",2),true);
            case "closure" -> ()->call(b,"POST","/api/v1/admin/closures",Map.of("roomId",Long.toString(r),"startAt","2027-01-05T11:05:00+09:00","endAt","2027-01-05T11:06:00+09:00","reason","가상 경합"),true);
            case "cancel" -> ()->call(a,"DELETE","/api/v1/reservations/"+id,null,true);
            default -> ()->call(b,"POST","/api/v1/reservations",Map.of("roomId",Long.toString(r),"startAt",at("11:00").toString(),"endAt",at("12:00").toString(),"attendeeCount",2),true);
        };
        var responses=race(kind.equals("member")?"members":"rooms",kind.equals("member")?a.id:r,()->extend(a,id,"12:00"),second);
        if(kind.equals("cancel")) {
            assertThat(responses.get(1).statusCode()).isEqualTo(204);assertThat(jdbc.queryForObject("SELECT status FROM reservations WHERE id=?",String.class,id)).isEqualTo("CANCELLED");
            if(responses.get(0).statusCode()!=200)problem(responses.get(0),409,"RESERVATION_EXTENSION_UNAVAILABLE");
        } else {
            assertThat((responses.get(0).statusCode()==200?1:0)+(responses.get(1).statusCode()==201?1:0)).isEqualTo(1);
            if(responses.get(0).statusCode()!=200)problem(responses.get(0),409,kind.equals("member")?"MEMBER_RESERVATION_CONFLICT":"RESERVATION_CONFLICT");
            if(responses.get(1).statusCode()!=201)problem(responses.get(1),409,kind.equals("closure")?"CLOSURE_CONFLICT":kind.equals("member")?"MEMBER_RESERVATION_CONFLICT":"RESERVATION_CONFLICT");
        }
        assertThat(audits()).isEqualTo(responses.get(0).statusCode()==200?1:0);assertNoOverlap();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations x JOIN closures c ON x.room_id=c.room_id AND x.status='ACTIVE' AND c.status='ACTIVE' AND x.start_at<c.end_at AND x.end_at>c.start_at",Long.class)).isZero();
    }
    List<HttpResponse<String>> race(String table,long id,Callable<HttpResponse<String>> first,Callable<HttpResponse<String>> second) throws Exception {
        var pool=Executors.newFixedThreadPool(2);
        try(var c=dataSource.getConnection()) {
            try {hold(c,table,id);var x=pool.submit(first);awaitBlocked(1);var y=pool.submit(second);awaitBlocked(2);c.commit();return List.of(x.get(15,TimeUnit.SECONDS),y.get(15,TimeUnit.SECONDS));}
            finally {c.rollback();pool.shutdownNow();pool.close();}
        }
    }
    void hold(Connection c,String table,long id)throws Exception {c.setAutoCommit(false);try(var s=c.prepareStatement("SELECT id FROM "+table+" WHERE id=? FOR UPDATE")){s.setLong(1,id);s.executeQuery().close();}}
    void awaitBlocked(int count)throws Exception {
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<until){if(jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND state='active' AND cardinality(pg_blocking_pids(pid))>0 AND lower(query) LIKE '%for%update%'",Long.class)>=count)return;Thread.sleep(20);}
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND state='active' AND cardinality(pg_blocking_pids(pid))>0 AND lower(query) LIKE '%for%update%'",Long.class)).isGreaterThanOrEqualTo(count);
    }
    long room(){return jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES (?,'가상시설',4,'ACTIVE') RETURNING id",Long.class,"가상룸"+UUID.randomUUID());}
    long book(Actor a,long room,String start,String end){return jdbc.queryForObject("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status,created_at,updated_at) VALUES (?,?,?,?,2,'ACTIVE',?,?) RETURNING id",Long.class,a.id,room,at(start).atOffset(ZoneOffset.UTC),at(end).atOffset(ZoneOffset.UTC),NOW.atOffset(ZoneOffset.UTC),NOW.atOffset(ZoneOffset.UTC));}
    void cancelFixture(long id){jdbc.update("UPDATE reservations SET status='CANCELLED',cancelled_at=?,cancelled_by=member_id WHERE id=?",NOW.atOffset(ZoneOffset.UTC),id);}
    Instant end(long id){return jdbc.queryForObject("SELECT end_at FROM reservations WHERE id=?",OffsetDateTime.class,id).toInstant();}
    long audits(){return jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action='RESERVATION_EXTENDED'",Long.class);}
    void assertNoOverlap(){assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations a JOIN reservations b ON a.id<b.id AND a.status='ACTIVE' AND b.status='ACTIVE' AND (a.room_id=b.room_id OR a.member_id=b.member_id) AND a.start_at<b.end_at AND a.end_at>b.start_at",Long.class)).isZero();}
    Actor actor(String role)throws Exception {
        String email=UUID.randomUUID()+"@example.test";long id=jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES (?,?,'가상회원',?) RETURNING id",Long.class,email,hash,role);
        var a=new Actor(id,client(),null);String token=text(call(a,"GET","/api/v1/auth/csrf",null,false),"token");a=new Actor(id,a.client,token);
        assertThat(call(a,"POST","/api/v1/auth/login",Map.of("email",email,"password",PASSWORD),true).statusCode()).isEqualTo(200);
        return new Actor(id,a.client,text(call(a,"GET","/api/v1/auth/csrf",null,false),"token"));
    }
    HttpClient client(){var c=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(5)).build();clients.add(c);return c;}
    HttpResponse<String> extend(Actor a,long id,String end)throws Exception{return call(a,"PATCH",path(id),Map.of("endAt",at(end).toString()),true);}
    HttpResponse<String> call(Actor a,String method,String path,Object data,boolean csrf)throws Exception{return raw(a,method,path,data==null?null:json.writeValueAsString(data),csrf);}
    HttpResponse<String> raw(Actor a,String method,String path,String data,boolean csrf)throws Exception {
        var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(15)).header("Content-Type","application/json");
        if(csrf&&a.csrf!=null)b.header("X-CSRF-TOKEN",a.csrf);return a.client.send(b.method(method,data==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(data)).build(),HttpResponse.BodyHandlers.ofString());
    }
    JsonNode body(HttpResponse<String> r){return json.readTree(r.body());}
    String text(HttpResponse<String> r,String field){return body(r).path(field).stringValue();}
    void problem(HttpResponse<String> r,int status,String code){assertThat(r.statusCode()).isEqualTo(status);assertThat(text(r,"code")).isEqualTo(code);assertThat(r.headers().firstValue("Content-Type").orElse("")).contains("application/problem+json");}
    static String path(long id){return "/api/v1/reservations/"+id+"/extension";}
    static Instant at(String hm){return t("2027-01-05T"+hm+"+09:00");}
    static Instant t(String value){return OffsetDateTime.parse(value).toInstant();}
    record Actor(long id,HttpClient client,String csrf){}
    @TestConfiguration static class TimeConfig {@Bean @Primary TestClock testClock(){return new TestClock();}}
    static final class TestClock extends Clock {
        final AtomicReference<Instant> now=new AtomicReference<>(NOW);
        public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return now.get();}
    }
}
