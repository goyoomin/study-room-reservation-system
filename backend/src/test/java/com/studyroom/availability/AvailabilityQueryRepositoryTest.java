package com.studyroom.availability;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.transaction.TransactionException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AvailabilityQueryRepositoryTest {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    @DynamicPropertySource static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", DB::getJdbcUrl);
        r.add("spring.datasource.username", DB::getUsername);
        r.add("spring.datasource.password", DB::getPassword);
    }
    @Autowired AvailabilityQueryRepository repository;
    @Autowired JdbcTemplate jdbc;
    long member, otherMember, admin, room, otherRoom, inactiveRoom;
    final TimeRange day = range("2026-12-08T09:00", "2026-12-08T22:00");

    @BeforeEach void fixtures() {
        jdbc.execute("TRUNCATE audit_logs, reservations, closures, rooms, members RESTART IDENTITY CASCADE");
        member = member("member@example.test", "USER"); otherMember = member("other@example.test", "USER");
        admin = member("admin@example.test", "ADMIN");
        room = room("조회 대상", "ACTIVE"); otherRoom = room("다른 룸", "ACTIVE"); inactiveRoom = room("비활성 룸", "INACTIVE");
    }

    @Test void activeEmptyRoomIsPresentWhileInactiveAndMissingRoomsAreIndistinguishable() {
        var result = repository.findActiveRoomOccupancy(room, day).orElseThrow();
        assertThat(result.reservations()).isEmpty(); assertThat(result.closures()).isEmpty();
        assertThat(repository.findActiveRoomOccupancy(inactiveRoom, day)).isEmpty();
        assertThat(repository.findActiveRoomOccupancy(999999L, day)).isEmpty();
    }

    @Test void inactiveRoomHidesPreservedBookingsAndClosures() {
        reservation(inactiveRoom, member, range("2026-12-08T10:00", "2026-12-08T11:00"), false);
        closure(inactiveRoom, range("2026-12-08T11:00", "2026-12-08T12:00"), false);
        assertThat(repository.findActiveRoomOccupancy(inactiveRoom, day)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from reservations where room_id=?", Long.class, inactiveRoom)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from closures where room_id=?", Long.class, inactiveRoom)).isEqualTo(1L);
    }

    @Test void reservationsAreActiveOnlyTargetRoomAndChronologicallySorted() {
        var later = range("2026-12-08T13:00", "2026-12-08T14:00");
        var earlier = range("2026-12-08T09:00", "2026-12-08T10:00");
        reservation(room, member, later, false); reservation(room, member, earlier, false);
        reservation(room, member, range("2026-12-08T11:00", "2026-12-08T12:00"), true);
        reservation(otherRoom, otherMember, earlier, false);
        assertThat(repository.findActiveRoomOccupancy(room, day).orElseThrow().reservations()).containsExactly(earlier, later);
    }

    @Test void reservationSearchIncludesPartialOverlapWithoutClippingOriginalRanges() {
        var a = range("2026-12-08T09:30", "2026-12-08T10:30");
        var b = range("2026-12-08T10:30", "2026-12-08T11:30");
        reservation(room, member, b, false); reservation(room, member, a, false);
        var window = range("2026-12-08T10:00", "2026-12-08T11:00");
        assertThat(repository.findActiveRoomOccupancy(room, window).orElseThrow().reservations()).containsExactly(a, b);
    }

    @Test void reservationsTouchingQueryBoundariesAreExcluded() {
        reservation(room, member, range("2026-12-08T08:30", "2026-12-08T09:30"), false);
        var first = range("2026-12-08T09:30", "2026-12-08T10:00");
        var second = range("2026-12-08T11:00", "2026-12-08T11:30");
        reservation(room, member, first, false); reservation(room, member, second, false);
        reservation(room, member, range("2026-12-08T11:30", "2026-12-08T12:30"), false);
        var window = range("2026-12-08T09:30", "2026-12-08T11:30");
        assertThat(repository.findActiveRoomOccupancy(room, window).orElseThrow().reservations()).containsExactly(first, second);
    }

    @Test void reservationContainingEntireQueryRangeIsIncluded() {
        var occupied = range("2026-12-08T09:00", "2026-12-08T12:00"); reservation(room, member, occupied, false);
        assertThat(repository.findActiveRoomOccupancy(room, range("2026-12-08T10:00", "2026-12-08T11:00")).orElseThrow().reservations())
                .containsExactly(occupied);
    }

    @Test void closuresAreActiveOnlyTargetRoomAndChronologicallySorted() {
        var later = range("2026-12-08T16:00", "2026-12-08T17:00");
        var earlier = range("2026-12-08T10:00", "2026-12-08T11:00");
        closure(room, later, false); closure(room, earlier, false);
        closure(room, range("2026-12-08T12:00", "2026-12-08T13:00"), true);
        closure(otherRoom, earlier, false);
        assertThat(repository.findActiveRoomOccupancy(room, day).orElseThrow().closures()).containsExactly(earlier, later);
    }

    @Test void multiDayClosuresAreSelectedByOverlapRatherThanStartDate() {
        var a = range("2026-12-07T20:00", "2026-12-08T10:00");
        var b = range("2026-12-08T21:00", "2026-12-09T08:00");
        closure(room, b, false); closure(room, a, false);
        assertThat(repository.findActiveRoomOccupancy(room, day).orElseThrow().closures()).containsExactly(a, b);
    }

    @Test void closuresTouchingQueryBoundariesAndOtherDatesAreExcluded() {
        closure(room, range("2026-12-08T00:00", "2026-12-08T09:00"), false);
        closure(room, range("2026-12-08T22:00", "2026-12-09T08:00"), false);
        closure(room, range("2026-12-07T10:00", "2026-12-07T11:00"), false);
        assertThat(repository.findActiveRoomOccupancy(room, day).orElseThrow().closures()).isEmpty();
    }

    @Test void timezoneOffsetIsMappedToSameUtcInstantAndSubsecondPrecisionIsPreserved() {
        var occupied = new TimeRange(Instant.parse("2026-12-08T01:00:00.123456Z"), Instant.parse("2026-12-08T02:00:00.654321Z"));
        reservation(room, member, occupied, false);
        var result = repository.findActiveRoomOccupancy(room, day).orElseThrow();
        assertThat(result.reservations()).containsExactly(occupied);
        var touching = new TimeRange(occupied.endAt(), occupied.endAt().plusSeconds(1));
        assertThat(repository.findActiveRoomOccupancy(room, touching).orElseThrow().reservations()).isEmpty();
    }

    @Test void subMicrosecondWindowOverlapIsNotRoundedIntoAdjacency() {
        var occupied = range("2026-12-08T10:00", "2026-12-08T11:00");
        reservation(room, member, occupied, false);
        closure(otherRoom, occupied, false);
        var touchingEnd = new TimeRange(occupied.endAt().minusNanos(1), occupied.endAt().plusSeconds(1));
        var touchingStart = new TimeRange(occupied.startAt().minusSeconds(1), occupied.startAt().plusNanos(1));
        for (var window : List.of(touchingEnd, touchingStart)) {
            assertThat(repository.findActiveRoomOccupancy(room, window).orElseThrow().reservations()).containsExactly(occupied);
            assertThat(repository.findActiveRoomOccupancy(otherRoom, window).orElseThrow().closures()).containsExactly(occupied);
        }
        var adjacent = new TimeRange(occupied.endAt(), occupied.endAt().plusSeconds(1));
        assertThat(repository.findActiveRoomOccupancy(room, adjacent).orElseThrow().reservations()).isEmpty();
    }

    @Test void snapshotListsAreImmutableAndContainOnlyTimeRanges() {
        reservation(room, member, range("2026-12-08T10:00", "2026-12-08T11:00"), false);
        closure(room, range("2026-12-08T11:00", "2026-12-08T12:00"), false);
        var snapshot = repository.findActiveRoomOccupancy(room, day).orElseThrow();
        assertThat(snapshot.reservations()).hasSize(1); assertThat(snapshot.closures()).hasSize(1);
        assertThatThrownBy(snapshot.reservations()::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(snapshot.closures()::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test void reservationsInAnotherRoomDoNotPersonalizePublicAvailability() {
        reservation(otherRoom, member, range("2026-12-08T10:00", "2026-12-08T11:00"), false);
        var snapshot = repository.findActiveRoomOccupancy(room, day).orElseThrow();
        assertThat(calculate(snapshot)).hasSize(26);
    }

    @Test void cancellationAndReleaseRestoreAvailabilityUsingCommittedDatabaseState() {
        long reservation = reservation(room, member, range("2026-12-08T10:00", "2026-12-08T11:00"), false);
        long closure = closure(room, range("2026-12-08T11:00", "2026-12-08T12:00"), false);
        assertThat(calculate(repository.findActiveRoomOccupancy(room, day).orElseThrow())).hasSize(22);
        jdbc.update("UPDATE reservations SET status='CANCELLED',cancelled_at=?,cancelled_by=? WHERE id=?", at("2026-12-08T08:00"), member, reservation);
        jdbc.update("UPDATE closures SET status='RELEASED',released_at=?,released_by=? WHERE id=?", at("2026-12-08T08:00"), admin, closure);
        var snapshot = repository.findActiveRoomOccupancy(room, day).orElseThrow();
        assertThat(snapshot.reservations()).isEmpty(); assertThat(snapshot.closures()).isEmpty();
        assertThat(calculate(snapshot)).hasSize(26);
    }

    @Test void bigintRoomIdentityIsNotConvertedToJavascriptNumberPrecision() {
        long id = 9_007_199_254_740_993L;
        jdbc.update("INSERT INTO rooms(id,name,location,capacity,status) OVERRIDING SYSTEM VALUE VALUES (?,'큰 식별자','1층',4,'ACTIVE')", id);
        var occupied = range("2026-12-08T10:00", "2026-12-08T11:00");
        reservation(id, member, occupied, false);
        assertThat(repository.findActiveRoomOccupancy(id, day).orElseThrow().reservations()).containsExactly(occupied);
    }

    @Test @Order(Integer.MAX_VALUE) void databaseOutagePropagatesInsteadOfReturningAnEmptyAvailableRoom() {
        DB.stop();
        assertThatThrownBy(() -> repository.findActiveRoomOccupancy(room, day))
                .isInstanceOfAny(DataAccessException.class, TransactionException.class);
    }

    private List<TimeRange> calculate(AvailabilityQueryRepository.Snapshot snapshot) {
        var policy = new AvailabilityCalculator.Schedule(ZoneId.of("Asia/Seoul"), LocalTime.of(9,0), LocalTime.of(22,0), 30, 14);
        return new AvailabilityCalculator().calculate(LocalDate.of(2026,12,8), at("2026-12-08T08:00").toInstant(), policy,
                snapshot.reservations(), snapshot.closures());
    }
    private long member(String email, String role) {
        return jdbc.queryForObject("INSERT INTO members(email,password_hash,name,role) VALUES (?,'unused-test-hash','가상회원',?) RETURNING id", Long.class, email, role);
    }
    private long room(String name, String status) {
        return jdbc.queryForObject("INSERT INTO rooms(name,location,capacity,status) VALUES (?,'1층',4,?) RETURNING id", Long.class, name, status);
    }
    private long reservation(long roomId, long memberId, TimeRange range, boolean cancelled) {
        return jdbc.queryForObject("INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status,cancelled_at,cancelled_by) VALUES (?,?,?,?,1,?,?,?) RETURNING id",
                Long.class, memberId, roomId, range.startAt().atOffset(ZoneOffset.UTC), range.endAt().atOffset(ZoneOffset.UTC),
                cancelled ? "CANCELLED" : "ACTIVE", cancelled ? at("2026-12-08T08:00") : null, cancelled ? memberId : null);
    }
    private long closure(long roomId, TimeRange range, boolean released) {
        return jdbc.queryForObject("INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status,released_at,released_by) VALUES (?,?,?,?,'가상 점검',?,?,?) RETURNING id",
                Long.class, roomId, admin, range.startAt().atOffset(ZoneOffset.UTC), range.endAt().atOffset(ZoneOffset.UTC),
                released ? "RELEASED" : "ACTIVE", released ? at("2026-12-08T08:00") : null, released ? admin : null);
    }
    private static OffsetDateTime at(String local) { return OffsetDateTime.parse(local + "+09:00"); }
    private static TimeRange range(String start, String end) { return new TimeRange(at(start).toInstant(), at(end).toInstant()); }
}
