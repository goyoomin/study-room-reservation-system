package com.studyroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.studyroom.common.text.TextNormalizer;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class SchemaMigrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    static Flyway flyway;
    Connection connection;

    @BeforeAll
    static void migrate() {
        flyway = Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .cleanDisabled(true).load();
        flyway.migrate();
    }

    @BeforeEach
    void transaction() throws Exception {
        connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        connection.setAutoCommit(false);
    }

    @AfterEach
    void rollback() throws Exception {
        connection.rollback();
        connection.close();
    }

    @Test
    void migratesCoreSchemaAndExtension() throws Exception {
        assertThat(number("SELECT count(*) FROM information_schema.tables WHERE table_schema='public' "
                + "AND table_name IN ('members','rooms','reservations','closures','audit_logs')")).isEqualTo(5);
        assertThat(number("SELECT count(*) FROM pg_extension WHERE extname='btree_gist'")).isEqualTo(1);
        assertThat(number("SELECT count(*) FROM flyway_schema_history WHERE success AND version='001'")).isEqualTo(1);
    }

    @Test
    void rerunningMigrationPreservesExistingData() throws Exception {
        try (var committed = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             var statement = committed.createStatement()) {
            statement.executeUpdate("INSERT INTO rooms(name,location,capacity,status) VALUES ('migration-kept','1층',4,'ACTIVE')");
            try {
                assertThat(flyway.migrate().migrationsExecuted).isZero();
                assertThat(number("SELECT count(*) FROM rooms WHERE name='migration-kept'")).isEqualTo(1);
            } finally {
                statement.executeUpdate("DELETE FROM rooms WHERE name='migration-kept'");
            }
        }
    }

    @Test
    void rejectsNormalizedRoomNameDuplication() throws Exception {
        fixtures();
        failure("23505", "rooms_normalized_name_unique",
                "INSERT INTO rooms(name,location,capacity,status) VALUES ('room a','1층',4,'ACTIVE')");
    }

    @Test
    void rejectsFirstRoomNameWithSurroundingSpaces() throws Exception {
        failure("23514", "rooms_name_trimmed_check",
                "INSERT INTO rooms(name,location,capacity,status) VALUES ('  New room  ','1층',4,'ACTIVE')");
    }

    @Test
    void rejectsTabWrappedRoomNameAndEmail() throws Exception {
        fixtures();
        failure("23514", "rooms_name_trimmed_check",
                "INSERT INTO rooms(name,location,capacity,status) VALUES (?,'1층',4,'ACTIVE')", "\tRoom A\t");
        failure("23514", "members_email_normalized",
                "INSERT INTO members(email,password_hash,name,role) VALUES (?,'fake-hash','가상회원','USER')",
                "\tone@example.test\t");
    }

    @Test
    void rejectsWhitespaceOnlyRequiredTextAcrossFullWhitespaceSet() throws Exception {
        var fixture = fixtures();
        for (int codePoint : whitespaceCodePoints()) {
            String space = Character.toString(codePoint).repeat(2);
            failure("23514", "rooms_name_check", "UPDATE rooms SET name=? WHERE id=?", space, fixture.room());
            failure("23514", "rooms_location_check", "UPDATE rooms SET location=? WHERE id=?", space, fixture.room());
            failure("23514", "members_name_check", "UPDATE members SET name=? WHERE id=?", space, fixture.one());
            failure("23514", "members_email_normalized", "UPDATE members SET email=? WHERE id=?", space, fixture.one());
            long closure = closure(fixture.room(), fixture.admin(), "10:00", "11:00");
            failure("23514", "closures_reason_check", "UPDATE closures SET reason=? WHERE id=?", space, closure);
            execute("DELETE FROM closures WHERE id=?", closure);
        }
    }

    @Test
    void javaAndPostgresUseSameExplicitWhitespacePolicy() throws Exception {
        for (int codePoint : whitespaceCodePoints()) {
            String space = Character.toString(codePoint);
            String input = space + "Room\t가" + space;
            try (var statement = connection.prepareStatement("SELECT studyroom_trim_whitespace(?)")) {
                statement.setString(1, input);
                try (var result = statement.executeQuery()) {
                    result.next();
                    assertThat(result.getString(1)).as("U+%04X", codePoint).isEqualTo("Room\t가")
                            .isEqualTo(TextNormalizer.trimBoundaryWhitespace(input));
                }
            }
        }
    }

    private int[] whitespaceCodePoints() {
        return new int[]{9, 10, 11, 12, 13, 32, 133, 160, 5760,
                8192, 8193, 8194, 8195, 8196, 8197, 8198, 8199, 8200, 8201, 8202,
                8232, 8233, 8239, 8287, 12288};
    }

    @Test
    void upgradesV001RoomNameWithoutChangingIdentityOrCapacity() throws Exception {
        String name = "upgrade_" + java.util.UUID.randomUUID().toString().replace("-", "");
        try (var admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             var statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        }
        String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + name);
        Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).target("001").load().migrate();
        try (var old = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
             var statement = old.createStatement()) {
            long originalId;
            try (var inserted = statement.executeQuery("INSERT INTO rooms(name,location,capacity,status) "
                    + "VALUES ('  Legacy room  ','1층',4,'ACTIVE') RETURNING id")) {
                inserted.next(); originalId = inserted.getLong(1);
            }
            assertThat(Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load().migrate().migrationsExecuted).isEqualTo(3);
            try (var row = statement.executeQuery("SELECT id,name,capacity FROM rooms")) {
                assertThat(row.next()).isTrue();
                assertThat(row.getLong("id")).isEqualTo(originalId);
                assertThat(row.getString("name")).isEqualTo("Legacy room");
                assertThat(row.getInt("capacity")).isEqualTo(4);
                assertThat(row.next()).isFalse();
            }
        }
    }

    @Test
    void rejectsDuplicateAndUnnormalizedEmail() throws Exception {
        fixtures();
        failure("23505", "members_email_key", memberSql("one@example.test"));
        failure("23514", "members_email_normalized", memberSql(" ONE@example.test "));
    }

    @Test
    void rejectsInvalidMemberRoleAndSecurityVersion() throws Exception {
        var f = fixtures();
        failure("23514", "members_role_check", "UPDATE members SET role='ROOT' WHERE id=?", f.one());
        failure("23514", "members_security_version_check", "UPDATE members SET security_version=-1 WHERE id=?", f.one());
    }

    @Test
    void rejectsInvalidRoomCapacityAndBlankNames() throws Exception {
        var f = fixtures();
        for (int capacity : new int[]{0, 101}) {
            failure("23514", "rooms_capacity_check", "UPDATE rooms SET capacity=? WHERE id=?", capacity, f.room());
        }
        failure("23514", "rooms_name_check", "UPDATE rooms SET name='   ' WHERE id=?", f.room());
    }

    @Test
    void rejectsSameRoomOverlap() throws Exception {
        var f = fixtures();
        reservation(f.one(), f.room(), "10:00", "11:00");
        failure("23P01", "reservations_room_active_no_overlap", reservationSql(),
                f.two(), f.room(), time("10:30"), time("11:30"));
        assertThat(number("SELECT count(*) FROM reservations")).isEqualTo(1);
    }

    @Test
    void rejectsSameMemberOverlapAcrossRooms() throws Exception {
        var f = fixtures();
        reservation(f.one(), f.room(), "10:00", "11:00");
        failure("23P01", "reservations_member_active_no_overlap", reservationSql(),
                f.one(), f.otherRoom(), time("10:30"), time("11:30"));
    }

    @Test
    void allowsAdjacentReservationsAndDifferentMembersInDifferentRooms() throws Exception {
        var f = fixtures();
        reservation(f.one(), f.room(), "10:00", "11:00");
        reservation(f.two(), f.room(), "11:00", "12:00");
        reservation(f.two(), f.otherRoom(), "10:00", "11:00");
        assertThat(number("SELECT count(*) FROM reservations")).isEqualTo(3);
    }

    @Test
    void comparesInstantsAcrossTimezoneOffsets() throws Exception {
        var f = fixtures();
        reservation(f.one(), f.room(), "10:00", "11:00");
        failure("23P01", "reservations_room_active_no_overlap", reservationSql(),
                f.two(), f.room(), "2030-01-02T01:30:00Z", "2030-01-02T02:30:00Z");
    }

    @Test
    void cancelledReservationNoLongerBlocksRoomOrMember() throws Exception {
        var f = fixtures();
        long id = reservation(f.one(), f.room(), "10:00", "11:00");
        execute("UPDATE reservations SET status='CANCELLED',cancelled_at=now(),cancelled_by=member_id WHERE id=?", id);
        reservation(f.one(), f.room(), "10:00", "11:00");
        assertThat(number("SELECT count(*) FROM reservations WHERE status='ACTIVE'")).isEqualTo(1);
    }

    @Test
    void rejectsMissingOrForeignCancellationActor() throws Exception {
        var f = fixtures();
        long id = reservation(f.one(), f.room(), "10:00", "11:00");
        failure("23514", "reservations_cancellation_check", "UPDATE reservations SET status='CANCELLED' WHERE id=?", id);
        failure("23514", "reservations_cancellation_check",
                "UPDATE reservations SET status='CANCELLED',cancelled_at=now(),cancelled_by=? WHERE id=?", f.two(), id);
    }

    @Test
    void rejectsReversedIntervalsAndOutOfRangeAttendeeCount() throws Exception {
        var f = fixtures();
        failure("23514", "reservations_time_check", reservationSql(), f.one(), f.room(), time("11:00"), time("10:00"));
        long id = reservation(f.one(), f.room(), "10:00", "11:00");
        for (int count : new int[]{0, 101}) {
            failure("23514", "reservations_attendee_count_check", "UPDATE reservations SET attendee_count=? WHERE id=?", count, id);
        }
    }

    @Test
    void closureExclusionAllowsAdjacencyAndReleasedRanges() throws Exception {
        var f = fixtures();
        long id = closure(f.room(), f.admin(), "10:00", "11:00");
        failure("23P01", "closures_room_active_no_overlap", closureSql(), f.room(), f.admin(), time("10:30"), time("11:30"));
        closure(f.room(), f.admin(), "11:00", "12:00");
        execute("UPDATE closures SET status='RELEASED',released_at=now(),released_by=? WHERE id=?", f.admin(), id);
        closure(f.room(), f.admin(), "10:00", "11:00");
        assertThat(number("SELECT count(*) FROM closures WHERE status='ACTIVE'")).isEqualTo(2);
    }

    @Test
    void closureRequiresValidIntervalReasonAndReleaseMetadata() throws Exception {
        var f = fixtures();
        failure("23514", "closures_time_check", closureSql(), f.room(), f.admin(), time("11:00"), time("11:00"));
        long id = closure(f.room(), f.admin(), "10:00", "11:00");
        failure("23514", "closures_reason_check", "UPDATE closures SET reason=' ' WHERE id=?", id);
        failure("23514", "closures_release_check", "UPDATE closures SET status='RELEASED' WHERE id=?", id);
    }

    @Test
    void foreignKeysPreserveReservationHistory() throws Exception {
        var f = fixtures();
        reservation(f.one(), f.room(), "10:00", "11:00");
        failure("23503", "reservations_member_id_fkey", "DELETE FROM members WHERE id=?", f.one());
        failure("23503", "reservations_room_id_fkey", "DELETE FROM rooms WHERE id=?", f.room());
        assertThat(number("SELECT count(*) FROM reservations")).isEqualTo(1);
    }

    @Test
    void failureCanRollbackAllWritesInTransaction() throws Exception {
        var f = fixtures();
        reservation(f.one(), f.room(), "10:00", "11:00");
        var error = catchThrowableOfType(SQLException.class,
                () -> execute("UPDATE rooms SET capacity=0 WHERE id=?", f.room()));
        assertThat(error.getSQLState()).isEqualTo("23514");
        connection.rollback();
        assertThat(number("SELECT count(*) FROM reservations")).isZero();
        assertThat(number("SELECT count(*) FROM rooms")).isZero();
    }

    @Test
    void auditDistinguishesSystemFromMemberActor() throws Exception {
        var f = fixtures();
        execute("INSERT INTO audit_logs(actor_id,actor_type,action,resource_type,resource_id,changes) "
                + "VALUES (?,'MEMBER','ROOM_UPDATED','ROOM',?,'{\"capacity\":4}'),"
                + "(NULL,'SYSTEM','ADMIN_INITIALIZED','MEMBER',?,'{}')", f.admin(), f.room(), f.admin());
        failure("23514", "audit_logs_actor_check", "INSERT INTO audit_logs(actor_type,action,resource_type,resource_id,changes) "
                + "VALUES ('MEMBER','ROOM_UPDATED','ROOM',1,'{}')");
    }

    private Fixture fixtures() throws Exception {
        long one = number(memberSql("one@example.test") + " RETURNING id");
        long two = number(memberSql("two@example.test") + " RETURNING id");
        long admin = number("INSERT INTO members(email,password_hash,name,role) VALUES ('admin@example.test','fake-hash','운영자','ADMIN') RETURNING id");
        long room = number("INSERT INTO rooms(name,location,capacity,status) VALUES ('Room A','1층',4,'ACTIVE') RETURNING id");
        long other = number("INSERT INTO rooms(name,location,capacity,status) VALUES ('Room B','2층',4,'ACTIVE') RETURNING id");
        return new Fixture(one, two, admin, room, other);
    }

    private String memberSql(String email) {
        return "INSERT INTO members(email,password_hash,name,role) VALUES ('" + email + "','fake-hash','가상회원','USER')";
    }

    private String time(String hhmm) { return "2030-01-02T" + hhmm + ":00+09:00"; }
    private String reservationSql() {
        return "INSERT INTO reservations(member_id,room_id,start_at,end_at,attendee_count,status) VALUES (?,?,?::timestamptz,?::timestamptz,2,'ACTIVE') RETURNING id";
    }
    private long reservation(long member, long room, String start, String end) throws Exception {
        return number(reservationSql(), member, room, time(start), time(end));
    }
    private String closureSql() {
        return "INSERT INTO closures(room_id,created_by,start_at,end_at,reason,status) VALUES (?,?,?::timestamptz,?::timestamptz,'시설 점검','ACTIVE') RETURNING id";
    }
    private long closure(long room, long actor, String start, String end) throws Exception {
        return number(closureSql(), room, actor, time(start), time(end));
    }

    private long number(String sql, Object... arguments) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < arguments.length; i++) statement.setObject(i + 1, arguments[i]);
            try (var result = statement.executeQuery()) { result.next(); return result.getLong(1); }
        }
    }

    private void execute(String sql, Object... arguments) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < arguments.length; i++) statement.setObject(i + 1, arguments[i]);
            statement.execute();
        }
    }

    private void failure(String state, String constraint, String sql, Object... arguments) throws Exception {
        var savepoint = connection.setSavepoint();
        var error = catchThrowableOfType(PSQLException.class, () -> execute(sql, arguments));
        assertThat((Throwable) error).as(sql).isNotNull();
        assertThat(error.getSQLState()).isEqualTo(state);
        assertThat(error.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
        connection.rollback(savepoint);
    }

    private record Fixture(long one, long two, long admin, long room, long otherRoom) {}
}
